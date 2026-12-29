import { expect, test } from "vitest";
import type { CardView } from "../../../api/types/cards/CardView";
import type { Loan } from "../../../api/types/loans/Loan";
import type { PendingPurchase } from "../../../api/types/cards/PendingPurchase";
import { installmentsOf } from "../model/installments.ts";

const purchase = (p: Partial<PendingPurchase>) => ({ installments: 12, installments_left: 4, installment: 100, billed: 0, pending: 400, ...p }) as PendingPurchase;
const card = (currency: string, purchases: PendingPurchase[] | null) =>
  ({ summary: { account_id: currency, name: `Card ${currency}`, currency }, detail: purchases && { purchases } }) as unknown as CardView;
const loan = (l: Partial<Loan>) => ({ direction: "borrowed", currency: "COP", archived: false, owed: 1000, installment: 250, ...l }) as Loan;

test("adds up what is paid each month, by currency", () => {
  const cards = [
    card("COP", [purchase({}), purchase({ installments: 1, installments_left: 0, pending: 50 }), purchase({ installments_left: 0, billed: 100, pending: 100 })]),
    card("USD", [purchase({ installment: 7, pending: 28 })]),
    card("EUR", null),
  ];
  const loans = [loan({}), loan({ installment: null, owed: 30 }), loan({ owed: 90 }), loan({ direction: "lent" }), loan({ archived: true }), loan({ owed: 0 })];
  const [cop, usd, ...rest] = installmentsOf(cards, loans);
  expect(rest).toEqual([]);
  // The one whose last installment is already charged adds nothing to the month.
  expect(cop).toMatchObject({ currency: "COP", monthly: 100 + 250 + 90, pending: 400 + 100 + 1000 + 30 + 90 });
  expect([cop!.purchases.length, cop!.loans.length]).toEqual([2, 3]);
  expect(cop!.purchases[0]!.card).toEqual({ id: "COP", name: "Card COP" });
  expect(usd).toMatchObject({ currency: "USD", monthly: 7, pending: 28, loans: [] });
});
