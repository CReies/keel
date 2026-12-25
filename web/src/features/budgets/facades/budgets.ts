import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { readBudgets } from "../services/budgets.ts";

export const budgetsQuery = (month: string) => saved(["budgets", month], () => readBudgets(month));
export const useBudgets = (month: string) => useQuery({ ...budgetsQuery(month), placeholderData: keepPreviousData });
