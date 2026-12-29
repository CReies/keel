import { expect, test } from "vitest";
import type { Account } from "../../../api/types/accounts/Account";
import type { TransactionInput } from "../../../api/types/transactions/TransactionInput";
import type { Queued } from "../../../shared/lib/pending.ts";
import { asTransaction, taxOf, withQueued } from "./entries.ts";
import { filterRecent } from "./filter.ts";

const input = (extra: Partial<TransactionInput> = {}): TransactionInput => ({
  id: "t", date: "2027-03-10", kind: "expense", account_id: "a", to_account_id: null, amount: 100_00, to_amount: null, category_id: null,
  description: "", note: "", tags: [], charges_gmf: false, ...extra,
});
const queued = (d: TransactionInput, extra: Partial<Queued> = {}): Queued => ({ id: d.id, input: d, revision: "1", attempted: false, ...extra });
const account = (id: string, balance: number) => ({ id, balance, value: balance }) as Account;
const balances = (list: Queued[], today = "2027-03-15") => withQueued([account("a", 1_000_00), account("b", 0)], list, today).map((a) => a.balance);

test("the tax rounds like the server", () => {
  // The same cases as crates/domain/src/money/rate.rs.
  expect([1_000_00, 1_250_000_00, 1_24, 1_25, 89_900_50, 0, -500_00].map(taxOf)).toEqual([4_00, 5_000_00, 0, 1, 359_60, 0, 0]);
});

test("balances include what is waiting", () => {
  expect(balances([queued(input())])).toEqual([900_00, 0]);
  expect(balances([queued(input({ kind: "income" }))])).toEqual([1_100_00, 0]);
  expect(balances([queued(input({ amount: -100_00 }))])).toEqual([1_100_00, 0]);
  expect(balances([queued(input({ kind: "transfer", to_account_id: "b", charges_gmf: true }))])).toEqual([899_60, 100_00]);
  expect(balances([queued(input({ splits: [{ category_id: "x", amount: 60_00 }, { category_id: null, amount: 40_00 }] }))])).toEqual([900_00, 0]);
});

test("each side of a transfer counts on its day, and nothing before its date", () => {
  const t = input({ kind: "transfer", to_account_id: "b", to_amount: 30_00, to_date: "2027-03-20" });
  expect(balances([queued(t)])).toEqual([900_00, 0]);
  expect(balances([queued(t)], "2027-03-20")).toEqual([900_00, 30_00]);
  expect(balances([queued(t)], "2027-03-09")).toEqual([1_000_00, 0]);
});

test("does not count what was discarded or Keel already has", () => {
  const theirs = asTransaction(input());
  expect(balances([queued(input(), { discarded: true }), queued(input({ id: "u" }), { theirs })])).toEqual([1_000_00, 0]);
});

test("filters what is kept here like the server", () => {
  const categories = [{ id: "daily", parent_id: null }, { id: "comida", parent_id: "daily" }] as never;
  const list = [
    asTransaction(input({ id: "1", description: "Café", category_id: "comida", tags: ["trip"] })),
    asTransaction(input({ id: "2", note: "con CAFÉ", date: "2027-03-01" })),
    asTransaction(input({ id: "3", kind: "transfer", to_account_id: "b", charges_gmf: true })),
  ];
  const ids = (f: object) => filterRecent(list, f, categories).map((m) => m.id);
  expect(ids({ text: " cafe " })).toEqual(["1", "2"]);
  expect(ids({ category_id: "daily" })).toEqual(["1"]);
  expect(ids({ category_id: "daily", direct: true })).toEqual([]);
  expect(ids({ category_id: "comida", direct: true })).toEqual(["1"]);
  expect(ids({ category_id: "none" })).toEqual(["2"]);
  expect(ids({ category_id: "gmf" })).toEqual(["3"]);
  expect(ids({ account_id: "b" })).toEqual(["3"]);
  expect(ids({ account_id: "b", verified: true })).toEqual([]);
  expect(ids({ from: "2027-03-02", kind: "expense" })).toEqual(["1"]);
  expect(ids({ tag: "trip" })).toEqual(["1"]);
});
