import type { RowStatus } from "../../../api/types/import/RowStatus";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { describe } from "../../transactions/model/transactions.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Which Keel transaction the row joins. */
export function MatchedWith({ f }: { f: { row: { date: string; amount: number }; status: RowStatus; transaction: Transaction | null } }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  if (!f.transaction || (f.status !== "matches" && f.status !== "transfer")) return null;
  const v = describe(f.transaction, accounts, categories);
  return (
    <>
      {tr(", con {name}", { name: v.title })}
      {f.status === "transfer" && `, ${v.account}`}
      {f.transaction.date !== f.row.date && `, ${shortDate(f.transaction.date)}`}
      {f.status === "matches" && Math.abs(v.amount) !== Math.abs(f.row.amount) && (
        <>
          {", "}<Amount value={v.amount} currency={v.currency} />
        </>
      )}
    </>
  );
}
