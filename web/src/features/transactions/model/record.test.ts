import { expect, test } from "vitest";
import type { Account } from "../../../api/types/accounts/Account";
import type { Category } from "../../../api/types/categories/Category";
import { accountChoices, cardPurpose, categoryChoices, noticeFor, splitProblem } from "./record.ts";

const bank: Account = {
  id: "a", name: "A", kind: "bank", loan: null, currency: "COP", charges_gmf: false, archived: false,
  version: 1, balance: 0, value: 0, transactions: 0, closed_until: null, closed_change: 0,
};
const card: Account = { ...bank, id: "b", name: "B", kind: "card" };

test("a transfer never suggests its own destination as its source", () => {
  const { account, target } = accountChoices([card, bank], "transfer", [], undefined, card.id, card.id);
  expect(account).toBe(bank);
  expect(target).toBe(card);
  expect(cardPurpose("transfer", bank, card, false)).toBe("payment");
  expect(cardPurpose("transfer", card, bank, false)).toBe("withdrawal");
  expect(cardPurpose("expense", card, undefined, true)).toBe("refund");
});

test("a new expense excludes loans and archived accounts", () => {
  const { accounts } = accountChoices([{ ...bank, kind: "loan" }, { ...card, archived: true }], "expense", []);
  expect(accounts).toEqual([]);
});

test("the selected category stays in the six shortcuts without exposing system entries", () => {
  const items = Array.from({ length: 8 }, (_, i): Category => ({
    id: String(i), parent_id: null, name: String(i), system: i === 0, archived: false, kind: "expense",
  }));
  expect(categoryChoices(items, "expense", "7", ["0", "5"]).quick).toEqual(["5", "1", "2", "3", "4", "7"]);
});

test("the closing day is included and each part must have an amount", () => {
  const closed = { ...card, closed_until: "2026-05-14" };
  expect(noticeFor("2026-05-14", bank, closed)).toContain("B: cuadrada");
  expect(noticeFor("2026-05-15", bank, closed)).toBeUndefined();
  expect(splitProblem([null, 100], 0)).toBeTruthy();
  expect(splitProblem([40, 60], 1)).toBeTruthy();
  expect(splitProblem([40, 60], 0)).toBeUndefined();
});
