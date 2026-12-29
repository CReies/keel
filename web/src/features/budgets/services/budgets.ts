import type { BudgetInput } from "../../../api/types/budgets/BudgetInput";
import type { BudgetMonth } from "../../../api/types/budgets/BudgetMonth";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readBudgets = (month: string) => read<BudgetMonth>(`/budgets?month=${month}`);
export const setBudget = (d: BudgetInput) => request<BudgetMonth>("PUT", "/budgets", d);
