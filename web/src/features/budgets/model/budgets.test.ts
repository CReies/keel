import { expect, test } from "vitest";
import type { Category } from "../../../api/types/categories/Category";
import { averageOf, perDay, sortLines } from "./budgets.ts";

const category = (id: string, name: string, parent_id: string | null = null) => ({ id, name, parent_id, kind: "expense", archived: false, system: false }) as unknown as Category;
const CATEGORIES = [category("h", "Home"), category("l", "Light", "h"), category("a", "Water", "h"), category("c", "Food")];

test("the average of a category includes its subcategories and not another currency", () => {
  const of = (category_id: string | null, monthly: number, currency: "COP" | "USD" = "COP") => ({ category_id, monthly, currency });
  const averages = [of("h", 10), of("l", 20), of("a", 30), of("c", 40), of(null, 50), of("l", 60, "USD")];
  expect(averageOf("h", "COP", averages, CATEGORIES)).toBe(60);
  expect(averageOf("l", "COP", averages, CATEGORIES)).toBe(20);
  expect(averageOf("h", "USD", averages, CATEGORIES)).toBe(60);
});

test("each subcategory goes under its parent", () => {
  const line = (category_id: string, inside = false) => ({ category_id, inside, limit: 1, spent: 0 });
  expect(sortLines([line("l", true), line("h"), line("c"), line("a", true)], CATEGORIES).map((l) => l.name)).toEqual(["Food", "Home", "Light", "Water"]);
});

test("a day never offers more than what is left", () => {
  expect(perDay(100_000_00, 3)).toBe(33_333_00);
  expect(perDay(-1, 3)).toBe(0);
  expect(perDay(100, 0)).toBe(0);
});
