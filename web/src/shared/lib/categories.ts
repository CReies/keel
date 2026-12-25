import type { CSSProperties } from "react";
import type { Category } from "../../api/types/Category";

/** Each main category has a soft color or an edge, in the themes that have them, and its subcategories share it. */
export function softOf(id: string, categories: Category[]): CSSProperties {
  const main = categories.find((c) => c.id === id)?.parent_id ?? id;
  const place = categories.filter((c) => c.kind === "expense" && !c.parent_id).findIndex((c) => c.id === main);
  return { "--tint": `var(--soft-${Math.max(0, place) % 6})`, "--edge": `var(--tube-${Math.max(0, place) % 4})` } as CSSProperties;
}
