import type { Statement } from "../../../api/types/Statement";
import type { ProductStatements } from "../../../api/types/ProductStatements";
import type { Reading } from "../../../api/types/Reading";
import type { Product } from "../../../api/types/Product";
import type { AccountKind } from "../../../api/types/AccountKind";
import { addDays } from "../../../shared/lib/dates.ts";

export const PRODUCTS: Record<Product, { name: string; kind: AccountKind }> = {
  nequi: { name: "Nequi", kind: "wallet" },
  nu_account: { name: "Nu Cuenta", kind: "bank" },
  nu_card: { name: "Tarjeta Nu", kind: "card" },
  rappi_cuenta: { name: "RappiCuenta", kind: "wallet" },
  rappi_card: { name: "RappiCard", kind: "card" },
  davivienda_savings: { name: "Davivienda", kind: "bank" },
};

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
