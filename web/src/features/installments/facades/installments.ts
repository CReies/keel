import { useQueries } from "@tanstack/react-query";
import { cardQuery, useCards } from "../../cards/facades/cards.ts";
import { useLoans } from "../../loans/facades/loans.ts";

export function useInstallments() {
  const cards = useCards();
  const loans = useLoans();
  const views = useQueries({ queries: (cards.data ?? []).filter((c) => c.status).map((c) => cardQuery(c.account_id)) });
  return { cards, loans, views };
}
