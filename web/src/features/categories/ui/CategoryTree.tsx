import type { Category } from "../../../api/types/Category";
import type { Branch } from "../model/categories.ts";

type OnEdit = (c: Category) => void;

export function CategoryTree({ branches, onEdit }: { branches: Branch[]; onEdit: OnEdit }) {
  return (
    <ul className="tree">
      {branches.map(({ category, children }) => (
        <li key={category.id}>
          <Name category={category} onEdit={onEdit} />
          <ul>
            {children.map((c) => (
              <li key={c.id}>
                <Name category={c} onEdit={onEdit} />
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ul>
  );
}

function Name({ category: c, onEdit }: { category: Category; onEdit: OnEdit }) {
  if (c.system) return <span className="muted">{c.name}</span>;
  return (
    <button type="button" className="link" onClick={() => onEdit(c)}>
      {c.name}
      {c.archived && <span className="muted"> (archivada)</span>}
    </button>
  );
}
