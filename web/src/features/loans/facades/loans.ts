import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { listLoans } from "../services/loans.ts";

export const loansQuery = () => saved(["loans"], listLoans);
export const useLoans = () => useQuery(loansQuery());
