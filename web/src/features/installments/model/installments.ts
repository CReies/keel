import type { CardView } from "../../../api/types/cards/CardView";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Loan } from "../../../api/types/loans/Loan";
import type { PendingPurchase } from "../../../api/types/cards/PendingPurchase";

export interface CardPurchase {
  card: { id: string; name: string };
  purchase: PendingPurchase;
}

export interface Installments {
  currency: Currency;
  purchases: CardPurchase[];
  /** What the user owes. What others owe them is not here. */
  loans: Loan[];
  /** The next installment of each one, without the interest of the cards. */
  monthly: number;
  pending: number;
}

export const inInstallments = (p: PendingPurchase) => p.installments > 1;

/** What is still being paid little by little, one group per currency. */
export function installmentsOf(cards: CardView[], loans: Loan[]): Installments[] {
  const purchases = cards.flatMap(({ summary: s, detail }) =>
    (detail?.purchases ?? []).filter(inInstallments).map((purchase) => ({ currency: s.currency, card: { id: s.account_id, name: s.name }, purchase })),
  );
  const owed = loans.filter((l) => l.direction === "borrowed" && !l.archived && l.owed > 0);
  const currencies = new Set([...purchases, ...owed].map((x) => x.currency));
  return [...currencies].map((currency) => {
    const mine = purchases.filter((p) => p.currency === currency).map(({ card, purchase }) => ({ card, purchase }));
    const debts = owed.filter((l) => l.currency === currency);
    const add = (list: number[]) => list.reduce((a, b) => a + b, 0);
    return {
      currency,
      purchases: mine,
      loans: debts,
      monthly:
        add(mine.map(({ purchase: p }) => (p.installments_left ? p.installment : 0))) + add(debts.map((l) => Math.min(l.installment ?? 0, l.owed))),
      pending: add(mine.map(({ purchase: p }) => p.pending)) + add(debts.map((l) => l.owed)),
    };
  });
}
