import { parseAmount } from "../../../shared/lib/money/money.ts";
import type { Loan } from "../../../api/types/loans/Loan";
import type { LoanDirection } from "../../../api/types/loans/LoanDirection";
import type { LoanMovement } from "../../../api/types/loans/LoanMovement";
import { isPercent, formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { tr } from "../../../shared/language/tr.ts";

export const loanPath = (id: string) => `/prestamo?id=${id}`;

export const DIRECTION_NAME: Record<LoanDirection, string> = { borrowed: tr("Debo"), lent: tr("Me deben") };

const MOVEMENT_NAME: Record<LoanMovement["kind"], string> = {
  disbursement: tr("Préstamo"),
  payment: tr("Abono"),
  interest: tr("Intereses o cargos"),
  adjustment: tr("Ajuste"),
};
export const movementName = (m: LoanMovement) => MOVEMENT_NAME[m.kind];

/** Everything that was owed at some point, to know how much of it is paid. */
export const loanTotal = (l: Loan) => Math.max(0, l.owed) + l.repaid;

/** What is wrong with a rate, if anything. */
const rateError = (annual: string) => (!annual || isPercent(annual) ? undefined : tr("Escribe la tasa, como {number}.", { number: formatDecimal("9.5") }));

export function situationOf(l: Loan) {
  if (l.owed <= 0) return tr("Está pagado.");
  return l.direction === "borrowed" ? tr("Es lo que debes.") : tr("Es lo que te deben.");
}

export type Terms = { annual: string; due: string; installment: string };
export type TermErrors = { annual?: string | undefined; installment?: string | undefined };

export const termErrors = (t: Terms): TermErrors => ({
  annual: rateError(t.annual),
  installment: !t.installment || parseAmount(t.installment) !== null ? undefined : tr("Ese monto no se puede leer."),
});
