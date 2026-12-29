import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useState } from "react";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useTransactions } from "../facades/transactions.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { useDebounced } from "../../../shared/lib/debounce.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { describe } from "../model/transactions.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Chooses an expense or income that is already recorded. */
export function MovementPicker(p: {
  kind: "expense" | "income";
  currency: Currency;
  value: string;
  onChange: (m: Transaction) => void;
  error?: string | undefined;
  /** Whether what was bought with a card also counts. */
  cards?: boolean;
}) {
  const [text, setText] = useState("");
  const search = useDebounced(text.trim(), 300);
  const q = useTransactions({ kind: p.kind, ...(search && { text: search }) });
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const usable = new Set(accounts.filter((a) => a.currency === p.currency && a.kind !== "loan" && (p.cards || a.kind !== "card")).map((a) => a.id));
  const list = (q.data?.pages ?? []).flatMap((x) => x.transactions).filter((m) => {
    const main = m.entries.filter((e) => e.role === "main");
    const sign = p.kind === "expense" ? -1 : 1;
    return usable.has(main[0]?.account_id ?? "") && (p.cards || main.length === 1) && sign * main.reduce((s, e) => s + e.amount, 0) > 0;
  });
  return (
    <>
      <Field label={tr("Buscar el movimiento")} error={p.error}>
        {(a) => <input {...a} type="search" value={text} autoComplete="off" onChange={(e) => setText(e.target.value)} />}
      </Field>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <fieldset className="picker">
          <legend className="sr-only">{tr("Movimientos")}</legend>
          {list.map((m) => {
            const v = describe(m, accounts, categories);
            return (
              <label key={m.id} className="agenda-row">
                <span>
                  <input type="radio" name="movement" checked={p.value === m.id} onChange={() => p.onChange(m)} /> {v.title}
                  <span className="muted">
                    <Day date={m.date} />, {v.account}
                  </span>
                </span>
                <Amount value={v.amount} currency={v.currency} />
              </label>
            );
          })}
          {!list.length && <p className="muted">{tr("No hay movimientos que coincidan.")}</p>}
          {q.hasNextPage && (
            <button type="button" className="button quiet" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>
              {tr("Ver más")}
            </button>
          )}
        </fieldset>
      )}
    </>
  );
}
