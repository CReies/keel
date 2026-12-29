import type { CSSProperties } from "react";
import type { Category } from "../../../api/types/categories/Category";
import type { CategoryKind } from "../../../api/types/categories/CategoryKind";

export type Branch = { category: Category; children: Category[] };

/** The main ones of a kind, each with what it has inside. */
export const treeOf = (all: Category[], kind: CategoryKind): Branch[] =>
  all.filter((c) => c.kind === kind && !c.parent_id).map((category) => ({ category, children: childrenOf(all, category) }));

export const childrenOf = (all: Category[], category: Category) => all.filter((c) => c.parent_id === category.id);

/** Where a category can go: inside a main one of its kind. The archived one it is already in also counts. */
export const parentsFor = (all: Category[], kind: CategoryKind, category: Category | undefined, chosen: string) =>
  all.filter((c) => c.kind === kind && !c.parent_id && c.id !== category?.id && (!c.archived || c.id === chosen));

/** Each main category has a soft color or an edge, in the themes that have them, and its subcategories share it. */
export function softOf(id: string, categories: Category[]): CSSProperties {
  const main = categories.find((c) => c.id === id)?.parent_id ?? id;
  const place = categories.filter((c) => c.kind === "expense" && !c.parent_id).findIndex((c) => c.id === main);
  return { "--tint": `var(--soft-${Math.max(0, place) % 6})`, "--edge": `var(--tube-${Math.max(0, place) % 4})` } as CSSProperties;
}
