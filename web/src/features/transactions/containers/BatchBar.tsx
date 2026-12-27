import { useBatch, useRestore } from "../facades/changes.ts";
import { useDeferredValue, useState } from "react";
import { useCategories } from "../../categories/facades/categories.ts";
import type { BatchChange } from "../../../api/types/BatchChange";
import type { Transaction } from "../../../api/types/Transaction";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { today } from "../../../shared/lib/dates.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { CategoryOptions } from "../../../shared/ui/blocks/CategoryOptions.tsx";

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
      const skipped = r.skipped ? `. ${r.skipped} sin cambio porque no corresponde` : "";
      if (change.action === "delete") {
        notify(`${countTransactions(r.applied, "eliminado")}${skipped}`, () =>
          undo.mutateAsync(ids).then((d) => notify(countTransactions(d.applied, "recuperado"))),
        );
      } else notify(`${countTransactions(r.applied, "actualizado")}${skipped}`);
    }, notifyError);
  }

  return (
    <section className="batch" aria-label="Edición de varios movimientos">
      <p aria-live="polite">{n ? `${n} ${n === 1 ? "seleccionado" : "seleccionados"}` : "Toca los que quieras cambiar"}</p>
      <button type="button" className="button" disabled={!n || batch.isPending} onClick={() => setOpen(true)}>
        Cambiar
      </button>
      <button type="button" className="button danger" disabled={!n || batch.isPending} onClick={() => apply({ action: "delete" })}>
        Eliminar
      </button>
      <Sheet title={`Cambiar ${countTransactions(selectedTxs.length, "")}`} open={open} onClose={() => setOpen(false)}>
        <div className="form">
          <form className="action" onSubmit={(e) => (e.preventDefault(), apply({ action: "categorize", category_id: category || null }))}>
            <Field label="Categoría">
              {(a) => (
                <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                  <option value="">Sin categoría</option>
                  <CategoryOptions categories={categories.filter((c) => !c.system)} />
                </select>
              )}
            </Field>
            <button className="button">Cambiar categoría</button>
          </form>
          <form className="action" onSubmit={(e) => (e.preventDefault(), tag.trim() && apply({ action: "tag", tag }))}>
            <Field label="Etiqueta">{(a) => <input {...a} value={tag} maxLength={40} onChange={(e) => setTag(e.target.value)} />}</Field>
            <button className="button">Agregar etiqueta</button>
          </form>
          <form className="action" onSubmit={(e) => (e.preventDefault(), date && apply({ action: "change_date", date }))}>
            <Field label="Fecha">{(a) => <input {...a} type="date" value={date} onChange={(e) => setDate(e.target.value)} />}</Field>
            <button className="button">Cambiar fecha</button>
          </form>
        </div>
      </Sheet>
    </section>
  );
}

const countTransactions = (n: number, suffix: string) => `${n} ${n === 1 ? "movimiento" : "movimientos"}${suffix && ` ${suffix}${n === 1 ? "" : "s"}`}`;
