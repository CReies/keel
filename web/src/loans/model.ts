import type { Loan } from "../api/types/Loan";
import type { LoanDirection } from "../api/types/LoanDirection";
import type { LoanMovement } from "../api/types/LoanMovement";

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
