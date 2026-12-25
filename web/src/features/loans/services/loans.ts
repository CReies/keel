import type { Loan } from "../../../api/types/Loan";
import { read } from "../../../infrastructure/http/client.ts";

export const listLoans = () => read<Loan[]>("/loans");
