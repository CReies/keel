import { useState } from "react";
import type { Category } from "../../../api/types/categories/Category";
import { newId } from "../../../shared/lib/id.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useCategories, useChangeCategory, useCreateCategory } from "../facades/categories.ts";
import { treeOf } from "../model/categories.ts";
import { CategoryForm, type CategoryDraft } from "../ui/CategoryForm.tsx";
import { CategoryTree } from "../ui/CategoryTree.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Editing = { key: string; category?: Category };

export function Categories() {
  const q = useCategories();
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState<Editing>({ key: "" });
  const edit = (category?: Category) => {
    setCurrent({ key: newId(), ...(category && { category }) });
    setOpen(true);
  };
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return (
    <section aria-labelledby="t-categories">
      <header className="head">
        <h2 id="t-categories">{tr("Categorías")}</h2>
        <button type="button" className="button" onClick={() => edit()}>
          {tr("Agregar categoría")}
        </button>
      </header>
      <h3 id="t-expenses">{tr("Gastos")}</h3>
      <CategoryTree labelledBy="t-expenses" branches={treeOf(q.data, "expense")} onEdit={edit} />
      <h3 id="t-income">{tr("Ingresos")}</h3>
      <CategoryTree labelledBy="t-income" branches={treeOf(q.data, "income")} onEdit={edit} />
      <Sheet title={current.category ? tr("Editar categoría") : tr("Agregar categoría")} open={open} onClose={() => setOpen(false)}>
        <Editor key={current.key} category={current.category} all={q.data} onDone={() => setOpen(false)} />
      </Sheet>
    </section>
  );
}

function Editor({ category, all, onDone }: { category: Category | undefined; all: Category[]; onDone: () => void }) {
  const create = useCreateCategory();
  const change = useChangeCategory();
  const { isPending, error } = category ? change : create;
  function save({ name, kind, parent_id, archived }: CategoryDraft, notice: string) {
    const onSuccess = () => {
      onDone();
      notify(notice);
    };
    if (category) change.mutate({ id: category.id, name, archived, parent_id }, { onSuccess });
    else create.mutate({ name, kind, parent_id }, { onSuccess });
  }
  return <CategoryForm category={category} all={all} pending={isPending} error={error} onSubmit={save} />;
}
