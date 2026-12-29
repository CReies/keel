import { useState, type FormEvent } from "react";
import type { Category } from "../../../api/types/categories/Category";
import type { CategoryKind } from "../../../api/types/categories/CategoryKind";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { childrenOf, parentsFor } from "../model/categories.ts";
import { tr } from "../../../shared/language/tr.ts";

export type CategoryDraft = { name: string; kind: CategoryKind; parent_id: string | null; archived: boolean };

type Props = {
  category: Category | undefined;
  all: Category[];
  pending: boolean;
  error: unknown;
  /** With what to say once it is saved. */
  onSubmit: (d: CategoryDraft, notice: string) => void;
};

/** Creates a category or edits the one it receives, that stays in its kind. */
export function CategoryForm({ category, all, pending, error, onSubmit }: Props) {
  const [name, setName] = useState(category?.name ?? "");
  const [kind, setKind] = useState<CategoryKind>(category?.kind ?? "expense");
  const [parent, setParent] = useState(category?.parent_id ?? "");
  const [submitted, setSubmitted] = useState(false);
  const nameError = name.trim() ? undefined : tr("Escribe el nombre de la categoría.");
  const send = (archived: boolean, notice: string) => onSubmit({ name, kind, parent_id: parent || null, archived }, notice);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!nameError) send(category?.archived ?? false, tr("Categoría guardada"));
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={tr("Nombre")} error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className={category ? undefined : "pair"}>
        {!category && (
          <Field label={tr("Tipo")}>
            {(a) => (
              <select
                {...a}
                value={kind}
                onChange={(e) => {
                  setKind(e.target.value as CategoryKind);
                  setParent("");
                }}
              >
                <option value="expense">{tr("Gasto")}</option>
                <option value="income">{tr("Ingreso")}</option>
              </select>
            )}
          </Field>
        )}
        <Field label={tr("Dentro de")} help={helpFor(all, category, parent)}>
          {(a) => (
            <select {...a} value={parent} disabled={hasChildren(all, category)} onChange={(e) => setParent(e.target.value)}>
              <option value="">{tr("Ninguna, es principal")}</option>
              {parentsFor(all, kind, category, parent).map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      <SheetFoot error={error} pending={pending} label={tr("Guardar categoría")}>
        {category && (
          <button
            type="button"
            className="button quiet"
            disabled={pending}
            onClick={() => send(!category.archived, category.archived ? tr("Categoría reactivada") : tr("Categoría archivada"))}
          >
            {category.archived ? tr("Reactivar categoría") : tr("Archivar categoría")}
          </button>
        )}
      </SheetFoot>
    </form>
  );
}

const hasChildren = (all: Category[], category: Category | undefined) => category !== undefined && childrenOf(all, category).length > 0;

function helpFor(all: Category[], category: Category | undefined, parent: string) {
  if (hasChildren(all, category)) return tr("Tiene subcategorías: para ponerla dentro de otra, muévelas antes.");
  if (!category || parent === (category.parent_id ?? "")) return undefined;
  return tr("Sus movimientos y saldos no cambian. Los gráficos y presupuestos de los meses anteriores también la muestran en su nuevo lugar.");
}
