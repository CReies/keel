import { expect, test } from "vitest";
import type { Category } from "../../../api/types/categories/Category";
import { parentsFor, softOf, treeOf } from "./categories.ts";

const category = (id: string, extra: Partial<Category> = {}): Category => ({ id, name: id, kind: "expense", parent_id: null, archived: false, system: false, ...extra });
const food = category("food");
const home = category("home");
const old = category("old", { archived: true });
const lunch = category("lunch", { parent_id: "food" });
const salary = category("salary", { kind: "income" });
const all = [food, home, old, lunch, salary];

test("each main category has its own inside, and the kinds do not mix", () => {
  expect(treeOf(all, "expense")).toEqual([{ category: food, children: [lunch] }, { category: home, children: [] }, { category: old, children: [] }]);
  expect(treeOf(all, "income")).toEqual([{ category: salary, children: [] }]);
});

test("a category only goes inside a main one of its kind that is still in use", () => {
  expect(parentsFor(all, "expense", undefined, "")).toEqual([food, home]);
  expect(parentsFor(all, "expense", food, "")).toEqual([home]);
  expect(parentsFor(all, "income", undefined, "")).toEqual([salary]);
});

test("the archived one it is in can stay chosen", () => {
  expect(parentsFor(all, "expense", lunch, "old")).toEqual([food, home, old]);
});

test("a subcategory has the color of its main one", () => {
  expect(softOf("lunch", all)).toEqual(softOf("food", all));
  expect(softOf("home", all)).not.toEqual(softOf("food", all));
});
