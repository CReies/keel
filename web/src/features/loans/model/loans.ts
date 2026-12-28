import { parseAmount } from "../../../shared/lib/money.ts";
import type { Loan } from "../../../api/types/Loan";
import type { LoanDirection } from "../../../api/types/LoanDirection";
import type { LoanMovement } from "../../../api/types/LoanMovement";
import { isPercent, formatDecimal } from "../../../shared/lib/decimal.ts";

export const loanPath = (id: string) => `/prestamo?id=${id}`;

export const DIRECTION_NAME: Record<LoanDirection, string> = { borrowed: "Debo", lent: "Me deben" };

const MOVEMENT_NAME: Record<LoanMovement["kind"], string> = {
  disbursement: "Préstamo",
  payment: "Abono",
  interest: "Intereses o cargos",
  adjustment: "Ajuste",
};
export const movementName = (m: LoanMovement) => MOVEMENT_NAME[m.kind];

/** Everything that was owed at some point, to know how much of it is paid. */
export const loanTotal = (l: Loan) => Math.max(0, l.owed) + l.repaid;

/** What is wrong with a rate, if anything. */
const rateError = (annual: string) => (!annual || isPercent(annual) ? undefined : `Escribe la tasa, como ${formatDecimal("9.5")}.`);

export function situationOf(l: Loan) {
  if (l.owed <= 0) return "Está pagado.";
  return l.direction === "borrowed" ? "Es lo que debes." : "Es lo que te deben.";
}

export type Terms = { annual: string; due: string; installment: string };
export type TermErrors = { annual?: string | undefined; installment?: string | undefined };

export const termErrors = (t: Terms): TermErrors => ({
  annual: rateError(t.annual),
  installment: !t.installment || parseAmount(t.installment) !== null ? undefined : "Ese monto no se puede leer.",
});
