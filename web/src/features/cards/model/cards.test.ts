import { expect, test } from "vitest";
import type { Breakdown } from "../../../api/types/cards/Breakdown";
import type { CardSummary } from "../../../api/types/cards/CardSummary";
import { parseRate } from "../../../shared/lib/money/decimal.ts";
import { cardErrors, detailFor, draftOf } from "../../transactions/model/card.ts";
import { breakdownLines, missingText, percentLeft, totalsOf } from "./cards.ts";

const card = (name: string, limit: number, available: number, minimum = 0, due: string | null = null, currency: "COP" | "USD" = "COP"): CardSummary => ({
  account_id: name, name, currency, debt: limit - available,
  status: { last4: "1234", credit_limit: limit, available, minimum_pending: minimum, due, overdue: false, next_cutoff: "2027-01-10", missing_rates: [] },
});

test("adds up the limits of every card, without mixing currencies", () => {
  const unknown: CardSummary = { account_id: "x", name: "x", currency: "COP", debt: 500, status: null };
  const list = [card("a", 800, 565, 155, "2027-03-20"), card("b", 500, 451, 48, "2027-03-12"), unknown, card("c", 90, 90, 0, null, "USD")];
  const [cop, usd] = totalsOf(list);
  expect(cop).toMatchObject({ currency: "COP", limit: 1300, available: 1016, minimum: 203, due: "2027-03-12", pending: [unknown] });
  expect(usd).toMatchObject({ currency: "USD", limit: 90, available: 90, due: null });
});

test("the percentage left never claims full or empty when it is not", () => {
  expect([percentLeft(999, 1000), percentLeft(1, 1000), percentLeft(1000, 1000), percentLeft(0, 1000), percentLeft(5, 0)]).toEqual([99, 1, 100, 0, 0]);
});

test("the breakdown adds up to the minimum and hides what is zero", () => {
  const b: Breakdown = { single: 850, installments: 700, advances: 0, interest: 5, late_interest: 0, fees: 0, previous: 0, credit: 55 };
  const lines = breakdownLines(b);
  expect(lines.map((l) => l.amount)).toEqual([850, 700, 5, -55]);
  expect(lines.reduce((a, l) => a + l.amount, 0)).toBe(1500);
});

test("reads rates as they are typed", () => {
  expect(["25", "25,5", " 28.7775 % ", "", "mucho", "2,55555", "-3"].map(parseRate)).toEqual(["25", "25.5", "28.7775", null, null, null, null]);
  expect(missingText([])).toBeNull();
  expect(missingText(["purchase", "late"])).toContain("la tasa de compras y la tasa de mora");
});

test("only what can be deferred carries installments and a rate", () => {
  const d = { ...draftOf(null), installments: "3", rate: "25,5" };
  expect(detailFor("expense", d)).toEqual({ nature: "purchase", installments: 3, with_interest: true, annual_rate: "25.5", target_id: null });
  expect(detailFor("expense", { ...d, nature: "fee" })).toMatchObject({ nature: "fee", installments: 1, with_interest: false, annual_rate: null });
  expect(detailFor("payment", { ...d, target: "p" })).toMatchObject({ nature: "payment", installments: 1, target_id: "p" });
  expect(detailFor("withdrawal", { ...d, installments: "1" })).toMatchObject({ nature: "advance", with_interest: true });
  expect(detailFor(null, d)).toBeUndefined();
  expect(cardErrors("expense", { ...d, installments: "0", rate: "x" })).toMatchObject({ installments: expect.any(String), rate: expect.any(String) });
  expect(cardErrors("payment", { ...d, installments: "0" })).toEqual({});
});

test("editing a purchase in one installment keeps what the bank said", () => {
  const bank = { nature: "purchase", installments: 1, with_interest: true, annual_rate: null, target_id: null } as const;
  expect(detailFor("expense", draftOf(bank), bank)?.with_interest).toBe(true);
  expect(detailFor("expense", draftOf(null))?.with_interest).toBe(false);
});
