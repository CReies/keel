import type { BudgetMonth } from "../../../api/types/BudgetMonth";
import { read } from "../../../infrastructure/http/client.ts";

export const readBudgets = (month: string) => read<BudgetMonth>(`/budgets?month=${month}`);
