import { pluralize } from "../../../shared/lib/money/money.ts";
import { useBatch, useRestore } from "../facades/changes.ts";
import { useDeferredValue, useState } from "react";
import { useCategories } from "../../categories/facades/categories.ts";
import type { BatchChange } from "../../../api/types/transactions/BatchChange";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { today } from "../../../shared/lib/dates.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { CategoryOptions } from "../../../shared/ui/blocks/CategoryOptions.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function BatchBar({ selectedTxs, onDone }: { selectedTxs: Transaction[]; onDone: () => void }) {
  const { data: categories = [] } = useCategories();
  const [open, setOpen] = useState(false);
  const [category, setCategory] = useState("");
  const [tag, setTag] = useState("");
  const [date, setDate] = useState(today());
  const batch = useBatch(selectedTxs);
  const undo = useRestore();
  const n = useDeferredValue(selectedTxs.length);

  function apply(change: BatchChange) {
    const ids = selectedTxs.map((m) => m.id);
    // With what was deleted this bar goes away, and `mutate` would not say anything.
    void batch.mutateAsync(change).then((r) => {
      setOpen(false);
      onDone();
      const skipped = r.skipped ? ` ${tr("Sin cambio porque no corresponde: {count}.", { count: r.skipped })}` : "";
      if (change.action === "delete") {
        notify(`${tr("Eliminaste {count}.", { count: transactions(r.applied) })}${skipped}`, () =>
          undo.mutateAsync(ids).then((d) => notify(tr("Recuperaste {count}.", { count: transactions(d.applied) }))),
        );
      } else notify(`${tr("Cambiaste {count}.", { count: transactions(r.applied) })}${skipped}`);
    }, notifyError);
  }

  return (
    <section className="batch" aria-label={tr("Edición de varios movimientos")}>
      <p aria-live="polite">{n ? pluralize(n, "seleccionado") : tr("Toca los que quieras cambiar")}</p>
      <button type="button" className="button" disabled={!n || batch.isPending} onClick={() => setOpen(true)}>
        {tr("Cambiar")}
      </button>
      <button type="button" className="button danger" disabled={!n || batch.isPending} onClick={() => apply({ action: "delete" })}>
        {tr("Eliminar")}
      </button>
      <Sheet title={tr("Cambiar {count}", { count: transactions(selectedTxs.length) })} open={open} onClose={() => setOpen(false)}>
        <div className="form">
          <form className="action" onSubmit={(e) => (e.preventDefault(), apply({ action: "categorize", category_id: category || null }))}>
            <Field label={tr("Categoría")}>
              {(a) => (
                <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                  <option value="">{tr("Sin categoría")}</option>
                  <CategoryOptions categories={categories.filter((c) => !c.system)} />
                </select>
              )}
            </Field>
            <button className="button">{tr("Cambiar categoría")}</button>
          </form>
          <form className="action" onSubmit={(e) => (e.preventDefault(), tag.trim() && apply({ action: "tag", tag }))}>
            <Field label={tr("Etiqueta")}>{(a) => <input {...a} value={tag} maxLength={40} onChange={(e) => setTag(e.target.value)} />}</Field>
            <button className="button">{tr("Agregar etiqueta")}</button>
          </form>
          <form className="action" onSubmit={(e) => (e.preventDefault(), date && apply({ action: "change_date", date }))}>
            <Field label={tr("Fecha")}>{(a) => <input {...a} type="date" value={date} onChange={(e) => setDate(e.target.value)} />}</Field>
            <button className="button">{tr("Cambiar fecha")}</button>
          </form>
        </div>
      </Sheet>
    </section>
  );
}

const transactions = (n: number) => pluralize(n, "movimiento");
