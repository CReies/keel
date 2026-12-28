import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useAdjustment, useDeleteTransaction } from "../../transactions/facades/changes.ts";
import { useState } from "react";
import { useReconciliation } from "../facades/reconciliation.ts";
import { useClosing } from "../facades/accounts.ts";
import type { Closing } from "../../../api/types/Closing";
import type { Account } from "../../../api/types/Account";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { parseAmount, toInput } from "../../../shared/lib/money.ts";
import { today } from "../../../shared/lib/dates.ts";
import { useDebounced } from "../../../shared/lib/debounce.ts";
import { newId } from "../../../shared/lib/id.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { useRecord } from "../../transactions/containers/RecordSheet.tsx";
import { Closings } from "./Closings.tsx";
import { Hint } from "./Hint.tsx";

export function Reconcile({ account }: { account: Account }) {
  const owes = account.kind === "card" || account.loan === "borrowed";
  const [date, setDate] = useState(today);
  const [text, setText] = useState("");
  // For a card the debt is typed as positive, as the bank shows it.
  const parsed = parseAmount(text);
  const balance = parsed === null ? null : owes ? -parsed || 0 : parsed;
  const queried = useDebounced(balance, 300);
  const q = useReconciliation(account.id, date, queried);
  const record = useRecord();
  const close = useClosing(account.id);
  const adjust = useAdjustment();
  const remove = useDeleteTransaction();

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
          {(a) => <AmountInput {...a} currency={account.currency} value={text} onChange={setText} signed placeholder="0" />}
        </Field>
        <Field label="A la fecha">
          {(a) => <input {...a} type="date" min="1990-01-01" max={today()} value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
        </Field>
      </div>
      <p className="line">
        <span>Keel tiene al <Day date={date} /></span>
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
                Cuadrar al <Day date={date} />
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
        El saldo al <Day date={closing.date} /> cambió en <Amount value={closing.change} currency={account.currency} signed /> después de cuadrar la cuenta.
      </p>
      {closing.changed.length > 0 && (
        <ul>
          {closing.changed.map((m) => (
            <li key={m.id}>
              {m.description || "Sin descripción"}, <Day date={m.date} />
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
