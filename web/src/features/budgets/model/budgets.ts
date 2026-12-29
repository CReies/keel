import type { AverageExpense } from "../../../api/types/dashboard/AverageExpense";
import type { BudgetLine } from "../../../api/types/budgets/BudgetLine";
import type { Category } from "../../../api/types/categories/Category";
import type { Currency } from "../../../api/types/shared/Currency";
import { locale } from "../../../shared/language/current.ts";

/** What a category costs a month, with its subcategories. */
export function averageOf(category: string, currency: Currency, averages: AverageExpense[], categories: Category[]): number {
  const own = (id: string | null) => id === category || categories.some((c) => c.id === id && c.parent_id === category);
  return averages.filter((a) => a.currency === currency && own(a.category_id)).reduce((s, a) => s + a.monthly, 0);
}

export interface BudgetRow extends BudgetLine {
  name: string;
}

/** Each main category followed by its subcategories, by name. */
export function sortLines(lines: BudgetLine[], categories: Category[]): BudgetRow[] {
  const nameOf = (id: string) => categories.find((c) => c.id === id)?.name ?? "?";
  const parentOf = (id: string) => categories.find((c) => c.id === id)?.parent_id ?? null;
  const key = (l: BudgetLine) => (l.inside ? `${nameOf(parentOf(l.category_id) ?? "")}\u0000${nameOf(l.category_id)}` : nameOf(l.category_id));
  return lines.map((l) => ({ ...l, name: nameOf(l.category_id) })).sort((a, b) => key(a).localeCompare(key(b), locale));
}

/** What can be spent each day until the end of the month, without cents. */
export const perDay = (left: number, days: number) => (left > 0 && days > 0 ? Math.floor(left / days / 100) * 100 : 0);
