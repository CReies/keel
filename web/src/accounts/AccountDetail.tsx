import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { applyBatch, restore } from "../features/transactions/services/transactions.ts";
import { useReconciliation } from "../features/accounts/facades/reconciliation.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useTransactions } from "../features/transactions/facades/transactions.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Closing } from "../api/types/Closing";
import type { Account } from "../api/types/Account";
import type { TransactionInput } from "../api/types/TransactionInput";
import type { Explanation } from "../api/types/Explanation";
import type { Transaction } from "../api/types/Transaction";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { pluralize, parseAmount, toInput } from "../shared/lib/money.ts";
import { shortDate, today } from "../shared/lib/dates.ts";
import { useDebounced } from "../shared/lib/debounce.ts";
import { newId } from "../shared/lib/id.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Loading, Failure } from "../shared/ui/blocks/states.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { useSearch } from "../shared/lib/route.ts";
import { accountPath } from "../features/accounts/model/accounts.ts";
import { describe, transactionsPath } from "../transactions/model.ts";
import { useRecord } from "../transactions/RecordSheet.tsx";
import { AccountSheet } from "./Accounts.tsx";

export function AccountDetail() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useAccounts();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const account = q.data.find((c) => c.id === id);
  if (!account) {
    return (
      <div className="empty">
        <p>Esa cuenta no existe.</p>
        <Link className="button" href="/cuentas">
          Ver cuentas
        </Link>
      </div>
    );
  }
  return <Detail key={account.id} account={account} />;
}

function Detail({ account }: { account: Account }) {
  const [editing, setEditing] = useState(false);
  return (
    <>
      <Link className="back" href={account.kind === "card" || account.kind === "loan" ? accountPath(account) : "/cuentas"}>
        {account.kind === "card" ? "Tarjeta" : account.kind === "loan" ? "Préstamo" : "Cuentas"}
      </Link>
      <header className="head">
        <h1>{account.name}</h1>
        <div className="steps">
          <Link className="button quiet" href={transactionsPath({ account_id: account.id })}>
            Ver movimientos
          </Link>
          {account.kind !== "loan" && (
            <button type="button" className="button quiet" onClick={() => setEditing(true)}>
              Editar
            </button>
          )}
        </div>
      </header>
      <BigFigure className="grand-total" value={account.balance} currency={account.currency} />
      <div className="reconciliation">
        <Reconcile account={account} />
        <Unverified account={account} />
      </div>
      <AccountSheet account={account} open={editing} onClose={() => setEditing(false)} />
    </>
  );
}

function Reconcile({ account }: { account: Account }) {
  const owes = account.kind === "card" || account.loan === "borrowed";
  const [date, setDate] = useState(today);
  const [text, setText] = useState("");
  // For a card the debt is typed as positive, as the bank shows it.
  const parsed = parseAmount(text);
  const balance = parsed === null ? null : owes ? -parsed || 0 : parsed;
  const queried = useDebounced(balance, 300);
  const q = useReconciliation(account.id, date, queried);
  const record = useRecord();
  const close = useWrite((c: { date: string; balance: number }) => request<Account>("POST", `/accounts/${account.id}/closings`, c));
  const adjust = useWrite((m: TransactionInput) => request<Transaction>("POST", "/transactions", m));
  const remove = useWrite((m: Transaction) => applyBatch([m], { action: "delete" }));

  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const comparing = balance !== queried || q.isPlaceholderData;
  const difference = balance === null ? null : q.data.difference;
  const last = q.data.closings[0];
  const alreadyClosed = q.data.closings.some((c) => c.date === date && c.balance === balance && !c.change);

  const makeAdjustment = (amount: number) =>
    adjust.mutate(
      {
        id: newId(), date, kind: "adjustment", account_id: account.id, to_account_id: null, amount, to_amount: null,
        category_id: null, description: "Ajuste al cuadrar", note: "", tags: [], charges_gmf: false,
      },
      {
        onSuccess: (m) => notify("Ajuste guardado", () => remove.mutateAsync(m).then(() => notify("Ajuste eliminado"))),
        onError: notifyError,
      },
    );

  return (
    <section aria-labelledby="t-reconcile">
      <h2 id="t-reconcile">Cuadrar</h2>
      {last && last.change !== 0 && (
        <ChangeNotice
          closing={last}
          account={account}
          onReview={() => {
            setDate(last.date);
            setText(toInput(owes ? -last.balance : last.balance));
          }}
        />
      )}
      <div className="pair compare">
        <Field label={owes ? "¿Cuánto debes según el banco?" : "¿Cuánto dice el banco?"}>
          {(a) => <AmountInput {...a} value={text} onChange={setText} signed placeholder="0" />}
        </Field>
        <Field label="A la fecha">
          {(a) => <input {...a} type="date" min="1990-01-01" max={today()} value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
        </Field>
      </div>
      <p className="line">
        <span>Keel tiene al {shortDate(date)}</span>
        <Amount value={q.data.keel_balance} currency={account.currency} />
      </p>
      <div className="verdict" role="status">
        {difference === null ? (
          text && <p className="error">Ese monto no se puede leer.</p>
        ) : comparing ? (
          <p className="muted">Comparando…</p>
        ) : difference === 0 ? (
          <>
            <p className="matches">Coincide con el banco.</p>
            {alreadyClosed ? (
              <p className="muted">Ya está cuadrada a esta fecha.</p>
            ) : (
              <button
                type="button"
                className="button strong"
                disabled={close.isPending}
                onClick={() => close.mutate({ date, balance: balance! }, { onSuccess: () => notify("Cuenta cuadrada"), onError: notifyError })}
              >
                Cuadrar al {shortDate(date)}
              </button>
            )}
          </>
        ) : (
          <p className="difference">
            <span>Diferencia</span>
            <Amount value={difference} currency={account.currency} signed />
          </p>
        )}
      </div>
      {!comparing && difference ? (
        <>
          <h3>{q.data.explanations.length ? "Puede deberse a esto" : "Ningún movimiento la explica"}</h3>
          <ul>
            {q.data.explanations.map((e) => (
              <li key={e.reason + e.ids.join()}>
                <Hint explanation={e} transactions={q.data.transactions} account={account} date={date} />
              </li>
            ))}
          </ul>
          <div className="actions">
            <button
              type="button"
              className="button"
              onClick={() => record(undefined, { kind: difference < 0 ? "expense" : "income", amount: Math.abs(difference), account_id: account.id, date })}
            >
              Registrar el que falta
            </button>
            <button type="button" className="button" disabled={adjust.isPending} onClick={() => makeAdjustment(difference)}>
              Ajustar la diferencia
            </button>
          </div>
          <p className="help">Un ajuste corrige el saldo y no cuenta como gasto ni como ingreso.</p>
        </>
      ) : null}
      {q.data.closings.length > 0 && <Closings closings={q.data.closings} account={account} />}
    </section>
  );
}

function ChangeNotice({ closing, account, onReview }: { closing: Closing; account: Account; onReview: () => void }) {
  return (
    <div className="change-notice" role="alert">
      <p>
        El saldo al {shortDate(closing.date)} cambió en <Amount value={closing.change} currency={account.currency} signed /> después de cuadrar la cuenta.
      </p>
      {closing.changed.length > 0 && (
        <ul>
          {closing.changed.map((m) => (
            <li key={m.id}>
              {m.description || "Sin descripción"}, {shortDate(m.date)}
              {m.deleted ? " (eliminado)" : ""}
            </li>
          ))}
        </ul>
      )}
      <button type="button" className="button" onClick={onReview}>
        Revisar esa fecha
      </button>
    </div>
  );
}

const amountIn = (m: Transaction, account: Account) =>
  m.entries.reduce((a, p) => (p.account_id === account.id ? a + p.amount : a), 0);

const TITLES: Record<Explanation["reason"], string> = {
  duplicate: "Está dos veces",
  pending: "El banco quizá no lo muestra todavía",
  inverted_sign: "Tiene el signo al revés",
  after_cutoff: "El banco ya lo contó y aquí tiene una fecha posterior",
  missing_gmf: "Le falta el 4x1000",
  missing_recurring: "El mes pasado hubo uno igual y este no está",
};

function Hint({ explanation: e, transactions, account, date }: { explanation: Explanation; transactions: Transaction[]; account: Account; date: string }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const record = useRecord();
  const remove = useWrite((m: Transaction) => applyBatch([m], { action: "delete" }));
  const undo = useWrite(restore);
  const own = e.ids.flatMap((id) => transactions.find((m) => m.id === id) ?? []);
  const last = own.at(-1);
  if (!last) return null;
  const openButton = (text: string) => (
    <button type="button" className="button" onClick={() => record(last)}>
      {text}
    </button>
  );
  const action = {
    duplicate: () => (
      <button
        type="button"
        className="button"
        disabled={remove.isPending}
        // The hint disappears on refresh: with `mutate` the notice would be lost.
        onClick={() =>
          void remove
            .mutateAsync(last)
            .then(() => notify("Movimiento eliminado", () => undo.mutateAsync([last.id]).then(() => notify("Movimiento recuperado"))))
            .catch(notifyError)
        }
      >
        Eliminar el del {shortDate(last.date)}
      </button>
    ),
    pending: () => null,
    inverted_sign: () => openButton("Corregir"),
    after_cutoff: () => openButton("Cambiar la fecha"),
    missing_gmf: () => openButton("Agregar el 4x1000"),
    missing_recurring: () => {
      const amount = amountIn(last, account);
      return (
        <button
          type="button"
          className="button"
          onClick={() =>
            record(undefined, {
              kind: amount < 0 ? "expense" : "income",
              amount: Math.abs(amount),
              account_id: account.id,
              date,
              description: last.description,
              category_id: last.entries[0]?.category_id ?? null,
            })
          }
        >
          Registrarlo
        </button>
      );
    },
  }[e.reason]();
  const sample = own.slice(0, 4);
  return (
    <div className="hint">
      <p>{own.length > 1 && e.reason === "pending" ? "El banco quizá no los muestra todavía" : TITLES[e.reason]}</p>
      {!e.explains_all && (
        <p className="muted">
          Explica <Amount value={e.amount} currency={account.currency} signed /> de la diferencia.
        </p>
      )}
      <ul>
        {sample.map((m) => (
          <li key={m.id} className="muted">
            {describe(m, accounts, categories).title}, {shortDate(m.date)}: <Amount value={amountIn(m, account)} currency={account.currency} signed />
          </li>
        ))}
        {own.length > sample.length && <li className="muted">y {own.length - sample.length} más</li>}
      </ul>
      {action}
    </div>
  );
}

function Closings({ closings, account }: { closings: Closing[]; account: Account }) {
  const reopen = useWrite((c: Closing) => request<Account>("DELETE", `/accounts/${account.id}/closings/${c.date}`));
  const close = useWrite((c: Closing) => request<Account>("POST", `/accounts/${account.id}/closings`, { date: c.date, balance: c.balance }));
  return (
    <details className="closings">
      <summary>Fechas cuadradas</summary>
      <ul>
        {closings.map((c) => (
          <li key={c.date} className="line">
            <span>
              {shortDate(c.date)}
              {c.change !== 0 && <span className="status error">Cambió después</span>}
            </span>
            <button
              type="button"
              className="button quiet"
              aria-label={`Quitar el cuadre del ${shortDate(c.date)}`}
              disabled={reopen.isPending}
              // The list disappears when the last one is removed: with `mutate` the notice would be lost.
              onClick={() =>
                void reopen
                  .mutateAsync(c)
                  .then(() => notify("Cuadre quitado", c.change ? undefined : () => close.mutateAsync(c).then(() => notify("Cuadre recuperado"))))
                  .catch(notifyError)
              }
            >
              Quitar
            </button>
            <Amount value={c.balance} currency={account.currency} />
          </li>
        ))}
      </ul>
    </details>
  );
}

function Unverified({ account }: { account: Account }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const q = useTransactions({ account_id: account.id, verified: false });
  const mark = useWrite((d: { list: Transaction[]; verified: boolean }) =>
    applyBatch(d.list, { action: "verify", account_id: account.id, verified: d.verified }),
  );
  const list = (q.data?.pages ?? []).flatMap((p) => p.transactions).filter((m) => m.kind !== "opening");
  const verify = (txs: Transaction[]) =>
    mark.mutate(
      { list: txs, verified: true },
      {
        onSuccess: () =>
          notify(txs.length === 1 ? "Movimiento verificado" : `${pluralize(txs.length, "movimiento")} verificados`, () =>
            mark.mutateAsync({ list: txs, verified: false }),
          ),
        onError: notifyError,
      },
    );
  return (
    <section aria-labelledby="t-verify">
      <h2 id="t-verify">Sin verificar</h2>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : list.length ? (
        <>
          <p className="muted">Marca los que ya viste en el banco.</p>
          <ul className="verify">
            {list.map((m) => {
              const v = describe(m, accounts, categories);
              return (
                <li key={m.id}>
                  <label className="row">
                    <input type="checkbox" checked={false} disabled={mark.isPending} onChange={() => verify([m])} />
                    <span className="row-text">
                      <span className="row-title">{v.title}</span>
                      <span className="muted">{shortDate(m.date)}</span>
                    </span>
                    <Amount value={amountIn(m, account)} currency={account.currency} signed />
                  </label>
                </li>
              );
            })}
          </ul>
          <div className="actions">
            {list.length > 1 && (
              <button type="button" className="button" disabled={mark.isPending} onClick={() => verify(list)}>
                Verificar {q.hasNextPage ? `estos ${list.length}` : "todos"}
              </button>
            )}
            {q.hasNextPage && (
              <button type="button" className="button quiet" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>
                Ver más
              </button>
            )}
          </div>
        </>
      ) : (
        <p className="muted">{account.transactions ? "Todos los movimientos están verificados." : "Esta cuenta aún no tiene movimientos."}</p>
      )}
    </section>
  );
}
