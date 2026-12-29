import type { Account } from "../../../api/types/accounts/Account";
import type { EntryView } from "../../../api/types/transactions/EntryView";
import type { FileView } from "../../../api/types/transactions/FileView";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { TransactionInput } from "../../../api/types/transactions/TransactionInput";
import type { Queued } from "../../../shared/lib/pending.ts";
import { region } from "../../../shared/lib/region.ts";
import { divide, ONE, scaled } from "../../../shared/lib/money/decimal.ts";

/** What the banks charge on an amount, rounded to the cent. The server calculates it again when it arrives. */
export function taxOf(amount: number): number {
  const percent = region().tax?.percent;
  return percent && amount > 0 ? Number(divide(BigInt(amount) * scaled(percent), 100n * ONE)) : 0;
}

/** The entries it will have in Keel. Only to show it meanwhile: the form already validated it. */
export function entriesOf(d: TransactionInput): EntryView[] {
  const entry = (account_id: string, amount: number, extra: Partial<EntryView> = {}): EntryView => ({
    account_id, amount, role: "main", category_id: d.category_id, date: null, verified: false, ...extra,
  });
  const sign = d.kind === "expense" ? -1 : 1;
  const main =
    d.kind === "transfer"
      ? [entry(d.account_id, -d.amount), entry(d.to_account_id ?? "", d.to_amount ?? d.amount, { date: d.to_date ?? null })]
      : d.splits?.length
        ? d.splits.map((s) => entry(d.account_id, sign * s.amount, { category_id: s.category_id }))
        : [entry(d.account_id, sign * d.amount)];
  const gmf = d.charges_gmf && (d.kind === "expense" || d.kind === "transfer") ? taxOf(d.amount) : 0;
  return gmf ? [...main, entry(d.account_id, -gmf, { role: "gmf", category_id: "gmf" })] : main;
}

/** As a transaction of Keel, to list and edit it. Version zero says it is only here. */
export const asTransaction = (d: TransactionInput, files: FileView[] = []): Transaction => ({
  id: d.id, date: d.date, kind: d.kind, description: d.description, note: d.note, tags: d.tags, version: 0, assistant: false, entries: entriesOf(d), card: d.card ?? null, files,
});

/** Those Keel does not have yet. */
export const isWaiting = (q: Queued) => !q.discarded && !q.theirs;

/** What Keel has between two dates, with what was changed here and it does not have yet. */
export function withWaitingBetween(list: Transaction[], queued: Queued[], from: string, to: string): Transaction[] {
  const changed = new Set(queued.filter((q) => !q.theirs).map((q) => q.id));
  const waiting = queued.filter(isWaiting).map((q) => asTransaction(q.input)).filter((t) => t.date >= from && t.date <= to);
  return [...list.filter((t) => !changed.has(t.id)), ...waiting];
}

/** The balances with what is still to be sent, up to today. */
export function withQueued(accounts: Account[], queued: Queued[], today: string): Account[] {
  const change = new Map<string, number>();
  for (const { input } of queued.filter(isWaiting)) {
    for (const e of entriesOf(input)) {
      if ((e.date ?? input.date) <= today) change.set(e.account_id, (change.get(e.account_id) ?? 0) + e.amount);
    }
  }
  if (!change.size) return accounts;
  return accounts.map((a) => {
    const extra = change.get(a.id) ?? 0;
    return extra ? { ...a, balance: a.balance + extra, value: a.value + extra } : a;
  });
}
