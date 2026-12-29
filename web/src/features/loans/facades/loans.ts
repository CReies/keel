
import { useQuery } from "@tanstack/react-query";
import type { Loan } from "../../../api/types/loans/Loan";
import type { LoanEdit } from "../../../api/types/loans/LoanEdit";
import type { LoanInterestInput } from "../../../api/types/loans/LoanInterestInput";
import type { LoanPaymentInput } from "../../../api/types/loans/LoanPaymentInput";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { ApiError } from "../../../shared/lib/errors.ts";
import { changeLoan, createLoan, deleteLoan, forgetPayment, listLoans, payLoan, setInterest } from "../services/loans.ts";

export const loansQuery = () => saved(["loans"], listLoans);
export const useLoans = () => useQuery(loansQuery());

export const useCreateLoan = () => useWrite(createLoan);
export const useChangeLoan = (id: string) => useWrite((d: LoanEdit) => changeLoan(id, d));
export const useDeleteLoan = (l: Loan) => useWrite(() => deleteLoan(l));
export const usePayLoan = (id: string) => useWrite((d: LoanPaymentInput) => payLoan(id, d));
export const useSetInterest = (id: string, payment: string) => useWrite((d: LoanInterestInput) => setInterest(id, payment, d));
export const useForgetPayment = (id: string, payment: string) => useWrite(() => forgetPayment(id, payment));

/** There is already a movement like the one that was going to be recorded. */
export const isDuplicate = (e: unknown) => e instanceof ApiError && e.code === "loan_money_recorded";
