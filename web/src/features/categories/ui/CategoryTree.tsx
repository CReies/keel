import type { Category } from "../../../api/types/categories/Category";
import type { Branch } from "../model/categories.ts";
import { tr } from "../../../shared/language/tr.ts";

type OnEdit = (c: Category) => void;

export function CategoryTree({ labelledBy, branches, onEdit }: { labelledBy: string; branches: Branch[]; onEdit: OnEdit }) {
  return (
    <ul className="tree" aria-labelledby={labelledBy}>
      {branches.map(({ category, children }) => (
        <li key={category.id}>
          <Name category={category} onEdit={onEdit} />
          {children.length > 0 && <Inside of={children} onEdit={onEdit} />}
        </li>
      ))}
    </ul>
  );
}

const Inside = ({ of, onEdit }: { of: Category[]; onEdit: OnEdit }) => (
  <ul>
    {of.map((c) => (
      <li key={c.id}>
        <Name category={c} onEdit={onEdit} />
      </li>
    ))}
  </ul>
);

function Name({ category: c, onEdit }: { category: Category; onEdit: OnEdit }) {
  if (c.system) return <span className="muted">{c.name}</span>;
  return (
    <button type="button" className="link" onClick={() => onEdit(c)}>
      {c.name}
      {c.archived && <span className="muted">{" "}{tr("(archivada)")}</span>}
    </button>
  );
}
