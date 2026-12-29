import type { BatchChange } from "../../../api/types/transactions/BatchChange";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { TransactionInput } from "../../../api/types/transactions/TransactionInput";
import { holdFiles } from "../../../infrastructure/offline/files.ts";
import { record, rewrite } from "../../../infrastructure/offline/outbox.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import type { NewFile } from "../../../shared/lib/pending.ts";
import { applyBatch, changeTransaction, confirmProposal, createTransaction, openingOf, restore } from "../services/transactions.ts";

export const readOpening = async (id: string) => (await openingOf(id)).transactions[0];
export const useAdjustment = () => useWrite(createTransaction);
export const useDeleteTransaction = () => useWrite((m: Transaction) => applyBatch([m], { action: "delete" }));
export const useRestore = () => useWrite(restore);
export const useBatch = (list: Transaction[]) => useWrite((change: BatchChange) => applyBatch(list, change));
export const useVerify = (id: string) =>
  useWrite((d: { list: Transaction[]; verified: boolean }) =>
    applyBatch(d.list, { action: "verify", account_id: id, verified: d.verified }),
  );

export function useSaveTransaction(tx: Transaction | undefined, proposal: boolean, added: NewFile[]) {
  function submit(input: TransactionInput) {
    if (proposal) return confirmProposal(input);
    return tx ? rewrite(input) : record(input);
  }

  return useWrite(async (input: TransactionInput) => {
    if (tx && !proposal && tx.version !== 0) return changeTransaction(tx, input);
    // At the same time: neither waits for the other if the page closes on the way.
    const [saved] = await Promise.all([submit(input), holdFiles(input.id, added)]);
    return saved;
  });
}
