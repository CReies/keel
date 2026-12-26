
import type { Loan } from "../../../api/types/Loan";
import type { LoanEdit } from "../../../api/types/LoanEdit";
import type { LoanInterestInput } from "../../../api/types/LoanInterestInput";
import type { LoanPaymentInput } from "../../../api/types/LoanPaymentInput";
import type { NewLoan } from "../../../api/types/NewLoan";
import { read, request } from "../../../infrastructure/http/client.ts";

export const listLoans = () => read<Loan[]>("/loans");
export const createLoan = (d: NewLoan) => request<Loan>("POST", "/loans", d);
export const changeLoan = (id: string, d: LoanEdit) => request<Loan>("PUT", `/loans/${id}`, d);
export const deleteLoan = (l: Loan) => request<null>("DELETE", `/loans/${l.id}?version=${l.version}`);
export const payLoan = (id: string, d: LoanPaymentInput) => request<Loan>("POST", `/loans/${id}/payments`, d);
export const setInterest = (id: string, payment: string, d: LoanInterestInput) => request<Loan>("PUT", `/loans/${id}/payments/${payment}/interest`, d);
export const forgetPayment = (id: string, payment: string) => request<Loan>("DELETE", `/loans/${id}/payments/${payment}`);
