import type { Transaction } from "../../../api/types/transactions/Transaction";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { today } from "../../../shared/lib/dates.ts";
import { applyBatch, createTransaction } from "../../transactions/services/transactions.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Corrects the cash of an account with an adjustment, and takes it back. */
export const useAdjustCash = () => useWrite(({ id, account, difference }: { id: string; account: string; difference: number }) =>
  createTransaction({
    id, date: today(), kind: "adjustment", account_id: account, to_account_id: null, amount: difference, to_amount: null,
    category_id: null, description: tr("Ajuste del efectivo"), note: "", tags: [], charges_gmf: false,
  }),
);
export const useUndoAdjustment = () => useWrite((t: Transaction) => applyBatch([t], { action: "delete" }));
