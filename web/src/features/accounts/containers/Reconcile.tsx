import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useAdjustment, useDeleteTransaction } from "../../transactions/facades/changes.ts";
import { useState } from "react";
import { useReconciliation } from "../facades/reconciliation.ts";
import { useClosing } from "../facades/accounts.ts";
import type { Closing } from "../../../api/types/accounts/Closing";
import type { Account } from "../../../api/types/accounts/Account";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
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
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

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
        category_id: null, description: tr("Ajuste al cuadrar"), note: "", tags: [], charges_gmf: false,
      },
      {
        onSuccess: (m) => notify(tr("Ajuste guardado"), () => remove.mutateAsync(m).then(() => notify(tr("Ajuste eliminado")))),
        onError: notifyError,
      },
    );

  return (
    <section aria-labelledby="t-reconcile">
      <h2 id="t-reconcile">{tr("Cuadrar")}</h2>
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
        <Field label={owes ? tr("¿Cuánto debes según el banco?") : tr("¿Cuánto dice el banco?")}>
          {(a) => <AmountInput {...a} currency={account.currency} value={text} onChange={setText} signed placeholder="0" />}
        </Field>
        <Field label={tr("A la fecha")}>
          {(a) => <input {...a} type="date" min="1990-01-01" max={today()} value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
        </Field>
      </div>
      <p className="line">
        <span>{rich("Keel tiene al {date}", { date: <Day date={date} /> })}</span>
        <Amount value={q.data.keel_balance} currency={account.currency} />
      </p>
      <div className="verdict" role="status">
        {difference === null ? (
          text && <p className="error">{tr("Ese monto no se puede leer.")}</p>
        ) : comparing ? (
          <p className="muted">{tr("Comparando…")}</p>
        ) : difference === 0 ? (
          <>
            <p className="matches">{tr("Coincide con el banco.")}</p>
            {alreadyClosed ? (
              <p className="muted">{tr("Ya está cuadrada a esta fecha.")}</p>
            ) : (
              <button
                type="button"
                className="button strong"
                disabled={close.isPending}
                onClick={() => close.mutate({ date, balance: balance! }, { onSuccess: () => notify(tr("Cuenta cuadrada")), onError: notifyError })}
              >
                {rich("Cuadrar al {date}", { date: <Day date={date} /> })}
              </button>
            )}
          </>
        ) : (
          <p className="difference">
            <span>{tr("Diferencia")}</span>
            <Amount value={difference} currency={account.currency} signed />
          </p>
        )}
      </div>
      {!comparing && difference ? (
        <>
          <h3>{q.data.explanations.length ? tr("Puede deberse a esto") : tr("Ningún movimiento la explica")}</h3>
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
              {tr("Registrar el que falta")}
            </button>
            <button type="button" className="button" disabled={adjust.isPending} onClick={() => makeAdjustment(difference)}>
              {tr("Ajustar la diferencia")}
            </button>
          </div>
          <p className="help">{tr("Un ajuste corrige el saldo y no cuenta como gasto ni como ingreso.")}</p>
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
        {rich("El saldo al {date} cambió en {amount} después de cuadrar la cuenta.", { date: <Day date={closing.date} />, amount: <Amount value={closing.change} currency={account.currency} signed /> })}
      </p>
      {closing.changed.length > 0 && (
        <ul>
          {closing.changed.map((m) => (
            <li key={m.id}>
              {m.description || tr("Sin descripción")}, <Day date={m.date} />
              {m.deleted ? ` (${tr("eliminado")})` : ""}
            </li>
          ))}
        </ul>
      )}
      <button type="button" className="button" onClick={onReview}>
        {tr("Revisar esa fecha")}
      </button>
    </div>
  );
}
