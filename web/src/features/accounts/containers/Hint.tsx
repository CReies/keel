import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useDeleteTransaction, useRestore } from "../../transactions/facades/changes.ts";
import { useAccounts } from "../facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { Account } from "../../../api/types/accounts/Account";
import type { Explanation } from "../../../api/types/accounts/Explanation";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { amountIn } from "../model/accounts.ts";
import { describe } from "../../transactions/model/transactions.ts";
import { useRecord } from "../../transactions/containers/RecordSheet.tsx";
import { taxName } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

const TITLES: Record<Exclude<Explanation["reason"], "missing_gmf">, string> = {
  duplicate: tr("Está dos veces"),
  pending: tr("El banco quizá no lo muestra todavía"),
  inverted_sign: tr("Tiene el signo al revés"),
  after_cutoff: tr("El banco ya lo contó y aquí tiene una fecha posterior"),
  missing_recurring: tr("El mes pasado hubo uno igual y este no está"),
};

function titleOf(reason: Explanation["reason"], count: number) {
  if (reason === "missing_gmf") return tr("Le falta el {taxName}", { taxName: taxName() });
  return reason === "pending" && count > 1 ? tr("El banco quizá no los muestra todavía") : TITLES[reason];
}

export function Hint({ explanation: e, transactions, account, date }: { explanation: Explanation; transactions: Transaction[]; account: Account; date: string }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const record = useRecord();
  const remove = useDeleteTransaction();
  const undo = useRestore();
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
            .then(() => notify(tr("Movimiento eliminado"), () => undo.mutateAsync([last.id]).then(() => notify(tr("Movimiento recuperado")))))
            .catch(notifyError)
        }
      >
        {rich("Eliminar el del {date}", { date: <Day date={last.date} /> })}
      </button>
    ),
    pending: () => null,
    inverted_sign: () => openButton(tr("Corregir")),
    after_cutoff: () => openButton(tr("Cambiar la fecha")),
    missing_gmf: () => openButton(tr("Agregar el {taxName}", { taxName: taxName() })),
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
          {tr("Registrarlo")}
        </button>
      );
    },
  }[e.reason]();
  const sample = own.slice(0, 4);
  return (
    <div className="hint">
      <p>{titleOf(e.reason, own.length)}</p>
      {!e.explains_all && (
        <p className="muted">
          {rich("Explica {amount} de la diferencia.", { amount: <Amount value={e.amount} currency={account.currency} signed /> })}
        </p>
      )}
      <ul>
        {sample.map((m) => (
          <li key={m.id} className="muted">
            {describe(m, accounts, categories).title}, <Day date={m.date} />: <Amount value={amountIn(m, account)} currency={account.currency} signed />
          </li>
        ))}
        {own.length > sample.length && <li className="muted">{tr("y {value} más", { value: own.length - sample.length })}</li>}
      </ul>
      {action}
    </div>
  );
}
