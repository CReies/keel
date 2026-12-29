import type { BatchChange } from "../../../api/types/transactions/BatchChange";
import type { BatchResult } from "../../../api/types/transactions/BatchResult";
import type { Suggestions } from "../../../api/types/transactions/Suggestions";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { TransactionFilter } from "../../../api/types/transactions/TransactionFilter";
import type { TransactionInput } from "../../../api/types/transactions/TransactionInput";
import type { TransactionPage } from "../../../api/types/transactions/TransactionPage";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readSuggestions = () => read<Suggestions>("/suggestions");

export function listTransactions(filter: TransactionFilter, before: string | null) {
  const q = new URLSearchParams(Object.entries(filter).map(([k, v]) => [k, String(v)]));
  if (before) q.set("before", before);
  return read<TransactionPage>(`/transactions?${q}`);
}

/** All of them: the list comes in pages. */
export async function listBetween(from: string, to: string) {
  const all: Transaction[] = [];
  let before: string | null = null;
  do {
    const page: TransactionPage = await listTransactions({ from, to, limit: 200 }, before);
    all.push(...page.transactions);
    before = page.next;
  } while (before);
  return all;
}

export const createTransaction = (t: TransactionInput) => request<Transaction>("POST", "/transactions", t);

export const applyBatch = (transactions: Transaction[], change: BatchChange) =>
  request<BatchResult>("POST", "/transactions/batch", {
    transactions: transactions.map(({ id, version }) => ({ id, version })),
    change,
  });

export const restore = (ids: string[]) => request<BatchResult>("POST", "/transactions/restore", { ids });

export const changeTransaction = (tx: Transaction, d: TransactionInput) =>
  request<Transaction>("PUT", `/transactions/${tx.id}`, { ...d, version: tx.version });

export const confirmProposal = (d: TransactionInput) => request<Transaction>("POST", `/proposals/${d.id}/confirm`, d);

export const openingOf = (id: string) => request<TransactionPage>("GET", `/transactions?kind=opening&account_id=${id}`);
