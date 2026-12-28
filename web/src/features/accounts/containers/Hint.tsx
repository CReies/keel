import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useDeleteTransaction, useRestore } from "../../transactions/facades/changes.ts";
import { useAccounts } from "../facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { Account } from "../../../api/types/Account";
import type { Explanation } from "../../../api/types/Explanation";
import type { Transaction } from "../../../api/types/Transaction";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { amountIn } from "../model/accounts.ts";
import { describe } from "../../transactions/model/transactions.ts";
import { useRecord } from "../../transactions/containers/RecordSheet.tsx";
import { taxName } from "../../../shared/lib/region.ts";

const TITLES: Record<Exclude<Explanation["reason"], "missing_gmf">, string> = {
  duplicate: "Está dos veces",
  pending: "El banco quizá no lo muestra todavía",
  inverted_sign: "Tiene el signo al revés",
  after_cutoff: "El banco ya lo contó y aquí tiene una fecha posterior",
  missing_recurring: "El mes pasado hubo uno igual y este no está",
};

function titleOf(reason: Explanation["reason"], count: number) {
  if (reason === "missing_gmf") return `Le falta el ${taxName()}`;
  return reason === "pending" && count > 1 ? "El banco quizá no los muestra todavía" : TITLES[reason];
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
            .then(() => notify("Movimiento eliminado", () => undo.mutateAsync([last.id]).then(() => notify("Movimiento recuperado"))))
            .catch(notifyError)
        }
      >
        Eliminar el del <Day date={last.date} />
      </button>
    ),
    pending: () => null,
    inverted_sign: () => openButton("Corregir"),
    after_cutoff: () => openButton("Cambiar la fecha"),
    missing_gmf: () => openButton(`Agregar el ${taxName()}`),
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
      <p>{titleOf(e.reason, own.length)}</p>
      {!e.explains_all && (
        <p className="muted">
          Explica <Amount value={e.amount} currency={account.currency} signed /> de la diferencia.
        </p>
      )}
      <ul>
        {sample.map((m) => (
          <li key={m.id} className="muted">
            {describe(m, accounts, categories).title}, <Day date={m.date} />: <Amount value={amountIn(m, account)} currency={account.currency} signed />
          </li>
        ))}
        {own.length > sample.length && <li className="muted">y {own.length - sample.length} más</li>}
      </ul>
      {action}
    </div>
  );
}
