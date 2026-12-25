import type { Category } from "../../../api/types/Category";
import type { CategoryKind } from "../../../api/types/CategoryKind";

export function CategoryOptions({ categories, kind }: { categories: Category[]; kind?: CategoryKind }) {
  const visible = categories.filter((c) => !c.archived && (!kind || c.kind === kind));
  const childrenOf = (id: string) => visible.filter((c) => c.parent_id === id);
  return visible
    .filter((c) => !c.parent_id)
    .map((c) =>
      childrenOf(c.id).length ? (
        <optgroup key={c.id} label={c.name}>
          <option value={c.id}>{c.name} (general)</option>
          {childrenOf(c.id).map((h) => (
            <option key={h.id} value={h.id}>
              {h.name}
            </option>
          ))}
        </optgroup>
      ) : (
        <option key={c.id} value={c.id}>
          {c.name}
        </option>
      ),
    );
}
