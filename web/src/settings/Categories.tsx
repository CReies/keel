import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useCategories } from "../api/queries.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Category } from "../api/types/Category";
import type { CategoryKind } from "../api/types/CategoryKind";
import { newId } from "../shared/lib/id.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";

type Editing = { key: string; category?: Category };

export function Categories() {
  const q = useCategories();
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState<Editing>({ key: "" });
  const openSheet = (category?: Category) => {
    setCurrent({ key: newId(), ...(category && { category }) });
    setOpen(true);
  };
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const list = (kind: CategoryKind) => {
    const button = (c: Category) =>
      c.system ? (
        <span className="muted">{c.name}</span>
      ) : (
        <button type="button" className="link" onClick={() => openSheet(c)}>
          {c.name}
          {c.archived && <span className="muted"> (archivada)</span>}
        </button>
      );
    return (
      <ul className="tree">
        {q.data
          .filter((c) => c.kind === kind && !c.parent_id)
          .map((c) => (
            <li key={c.id}>
              {button(c)}
              <ul>
                {q.data
                  .filter((h) => h.parent_id === c.id)
                  .map((h) => (
                    <li key={h.id}>{button(h)}</li>
                  ))}
              </ul>
            </li>
          ))}
      </ul>
    );
  };
  return (
    <section>
      <header className="head">
        <h2>Categorías</h2>
        <button type="button" className="button" onClick={() => openSheet()}>
          Agregar categoría
        </button>
      </header>
      <h3>Gastos</h3>
      {list("expense")}
      <h3>Ingresos</h3>
      {list("income")}
      <Sheet title={current.category ? "Editar categoría" : "Agregar categoría"} open={open} onClose={() => setOpen(false)}>
        <EditForm key={current.key} category={current.category} all={q.data} onDone={() => setOpen(false)} />
      </Sheet>
    </section>
  );
}

function EditForm({ category, all, onDone }: { category: Category | undefined; all: Category[]; onDone: () => void }) {
  const [name, setName] = useState(category?.name ?? "");
  const [kind, setKind] = useState<CategoryKind>("expense");
  const [parent, setParent] = useState(category?.parent_id ?? "");
  const hasChildren = all.some((c) => c.parent_id === category?.id);
  const parents = all.filter((c) => c.kind === (category?.kind ?? kind) && !c.parent_id && c.id !== category?.id && (!c.archived || c.id === parent));
  const moved = category !== undefined && parent !== (category.parent_id ?? "");
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((archived: boolean) =>
    category
      ? request<Category>("PUT", `/categories/${category.id}`, { name, archived, place: { parent_id: parent || null } })
      : request<Category>("POST", "/categories", { name, kind, parent_id: parent || null }),
  );
  const error = name.trim() ? undefined : "Escribe el nombre de la categoría.";
  const send = (archived: boolean, notice: string) =>
    save.mutate(archived, {
      onSuccess() {
        onDone();
        notify(notice);
      },
    });
  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!error) send(category?.archived ?? false, "Categoría guardada");
  }
  return (
    <form className="form" onSubmit={onSubmit} noValidate>
      <Field label="Nombre" error={submitted ? error : undefined}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className={category ? undefined : "pair"}>
        {!category && (
          <Field label="Tipo">
            {(a) => (
              <select
                {...a}
                value={kind}
                onChange={(e) => {
                  setKind(e.target.value as CategoryKind);
                  setParent("");
                }}
              >
                <option value="expense">Gasto</option>
                <option value="income">Ingreso</option>
              </select>
            )}
          </Field>
        )}
        <Field label="Dentro de" help={hasChildren ? "Tiene subcategorías: para ponerla dentro de otra, muévelas antes." : moved ? "Sus movimientos y saldos no cambian. Los gráficos y presupuestos de los meses anteriores también la muestran en su nuevo lugar." : undefined}>
          {(a) => (
            <select {...a} value={parent} disabled={hasChildren} onChange={(e) => setParent(e.target.value)}>
              <option value="">Ninguna, es principal</option>
              {parents.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Guardar categoría"}
        </button>
        {category && (
          <button
            type="button"
            className="button quiet"
            disabled={save.isPending}
            onClick={() => send(!category.archived, category.archived ? "Categoría reactivada" : "Categoría archivada")}
          >
            {category.archived ? "Reactivar categoría" : "Archivar categoría"}
          </button>
        )}
      </footer>
    </form>
  );
}
