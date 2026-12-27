import { useEffect, useState } from "react";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useSuggestions } from "../facades/transactions.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { CategoryOptions } from "../../../shared/ui/blocks/CategoryOptions.tsx";
import { KIND_NAME, readFilter, type FilterChange } from "../model/transactions.ts";

export function SearchBox({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  const [text, setText] = useState(value);
  useEffect(() => setText(value), [value]);
  useEffect(() => {
    if (text === value) return;
    const t = setTimeout(() => onChange(text), 250);
    return () => clearTimeout(t);
    // Only when typing: `onChange` changes on every render.
  }, [text]);
  return (
    <input
      type="search"
      id="search"
      aria-label="Buscar en descripciones y notas"
      placeholder="Buscar"
      enterKeyHint="search"
      autoComplete="off"
      value={text}
      onChange={(e) => setText(e.target.value)}
    />
  );
}

type FiltersProps = { filter: ReturnType<typeof readFilter>; applyFilter: (c: FilterChange) => void };

export function Filters({ filter, applyFilter }: FiltersProps) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const { data: suggestions } = useSuggestions();
  return (
    <>
      <Field label="Cuenta">
        {(a) => (
          <select {...a} value={filter.account_id ?? ""} onChange={(e) => applyFilter({ account_id: e.target.value })}>
            <option value="">Todas</option>
            {accounts.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        )}
      </Field>
      <Field label="Categoría">
        {(a) => (
          <select {...a} value={filter.category_id ?? ""} onChange={(e) => applyFilter({ category_id: e.target.value, direct: "" })}>
            <option value="">Todas</option>
            <option value="none">Sin categoría</option>
            <CategoryOptions categories={categories} />
          </select>
        )}
      </Field>
      {filter.category_id && categories.some((c) => c.parent_id === filter.category_id) && (
        <label className="check">
          <input type="checkbox" checked={Boolean(filter.direct)} onChange={(e) => applyFilter({ direct: e.target.checked ? "true" : "" })} />
          Sin sus subcategorías
        </label>
      )}
      <Field label="Tipo">
        {(a) => (
          <select {...a} value={filter.kind ?? ""} onChange={(e) => applyFilter({ kind: e.target.value })}>
            <option value="">Todos</option>
            {Object.entries(KIND_NAME).map(([k, n]) => (
              <option key={k} value={k}>
                {n}
              </option>
            ))}
          </select>
        )}
      </Field>
      <Field label="Desde">
        {(a) => <input {...a} type="date" value={filter.from ?? ""} max={filter.to} onChange={(e) => applyFilter({ from: e.target.value })} />}
      </Field>
      <Field label="Hasta">
        {(a) => <input {...a} type="date" value={filter.to ?? ""} min={filter.from} onChange={(e) => applyFilter({ to: e.target.value })} />}
      </Field>
      {Boolean(suggestions?.tags.length) && (
        <Field label="Etiqueta">
          {(a) => (
            <select {...a} value={filter.tag ?? ""} onChange={(e) => applyFilter({ tag: e.target.value })}>
              <option value="">Todas</option>
              {suggestions!.tags.map((t) => (
                <option key={t}>{t}</option>
              ))}
            </select>
          )}
        </Field>
      )}
    </>
  );
}
