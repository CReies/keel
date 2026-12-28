import type { Statement } from "../../../api/types/Statement";
import type { ProductStatements } from "../../../api/types/ProductStatements";
import type { Reading } from "../../../api/types/Reading";
import type { RowStatus } from "../../../api/types/RowStatus";
import { addDays } from "../../../shared/lib/dates.ts";

/** In the order they are reviewed. */
export const ROW_GROUPS: { status: RowStatus; title: string }[] = [
  { status: "new", title: "Nuevos" },
  { status: "matches", title: "Ya los registraste, se verifican" },
  { status: "transfer", title: "Se unen como transferencia" },
  { status: "skipped", title: "No entran" },
  { status: "already_imported", title: "Ya estaban" },
];

export const readingFor = (p: ProductStatements, account_id: string): Reading => ({
  account_id,
  product: p.product,
  rows: p.statements.flatMap((e) => e.rows),
  cutoffs: p.statements.map((e) => ({ to: e.to, balance: e.final_balance })),
  cards: p.statements.flatMap((e) => (e.card ? [e.card] : [])),
  skip: [],
  separate: [],
});

/** The balance and date a new account starts with so that the first statement matches. */
export function openingFor(e: Statement): { opening_balance: number; opening_date: string } {
  const opening_balance = e.final_balance - e.unexplained - e.rows.reduce((a, f) => a + f.amount, 0);
  return { opening_balance, opening_date: e.rows.length ? addDays(e.from, -1) : e.to };
}
