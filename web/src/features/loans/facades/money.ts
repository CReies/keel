import { useState } from "react";
import type { Account } from "../../../api/types/accounts/Account";
import type { Currency } from "../../../api/types/shared/Currency";
import type { LoanMoney } from "../../../api/types/loans/LoanMoney";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { newId } from "../../../shared/lib/id.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { cashAccounts } from "../../accounts/model/accounts.ts";

export const EXISTING = "existing";
export const NONE = "none";

export interface MoneyDraft {
  id: string;
  /** An account, or one of the other two answers. */
  place: string | undefined;
  movement: Transaction | undefined;
  repeated: boolean;
}

/** What is sent, or nothing if something is missing. */
function moneyOf(draft: MoneyDraft, account: Account | undefined): LoanMoney | null {
  if (draft.place === EXISTING) return draft.movement ? { source: "existing", transaction_id: draft.movement.id } : null;
  if (!account) return null;
  return { source: "new", transaction_id: draft.id, account_id: account.id, charges_gmf: account.charges_gmf, repeated: draft.repeated };
}

export function useMoney(currency: Currency) {
  const { data: accounts = [] } = useAccounts();
  const [draft, setDraft] = useState<MoneyDraft>(() => ({ id: newId(), place: undefined, movement: undefined, repeated: false }));
  const options = cashAccounts(accounts, currency);
  const other = draft.place === EXISTING || draft.place === NONE;
  const account = other ? undefined : (options.find((a) => a.id === draft.place) ?? options[0]);
  const existing = draft.place === EXISTING;
  const money = moneyOf(draft, account);
  return { draft, setDraft, options, place: account?.id ?? draft.place ?? NONE, existing, money, incomplete: existing && !draft.movement };
}
