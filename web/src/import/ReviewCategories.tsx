import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { ChosenCategory } from "../api/types/ChosenCategory";
import type { FoundCategory } from "../api/types/FoundCategory";
import type { SavedCategories } from "../api/types/SavedCategories";
import { newId } from "../shared/lib/id.ts";
import { pluralize } from "../shared/lib/money.ts";
import { notify } from "../shared/lib/toasts.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";

const keyOf = (c: FoundCategory, child = "") => `${c.kind}\u0000${c.name}\u0000${child}`;

/** The categories of Cashew that are missing. Those with subcategories come already chosen. */
export function ReviewCategories({ text, hasNext, onDone }: { text: string; hasNext: boolean; onDone: () => void }) {
  const [key] = useState(newId);
  const [changed, setChanged] = useState<ReadonlySet<string>>(new Set());
  const q = useQuery({
    queryKey: ["preview", key],
    queryFn: () => request<FoundCategory[]>("POST", "/imports/categories/preview", { text }),
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
  });
  const save = useWrite((chosen: ChosenCategory[]) => request<SavedCategories>("POST", "/imports/categories", chosen));
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;

  const missing = (c: FoundCategory) => c.children.filter((h) => !h.exists);
  const groups = q.data.filter((c) => missing(c).length);
  const alone = q.data.filter((c) => !c.exists && !c.children.length);
  const toggle = (k: string) =>
    setChanged((s) => {
      const n = new Set(s);
      if (!n.delete(k)) n.add(k);
      return n;
    });
  // The subcategories begin chosen and the rest do not: Keel already has its own main ones.
  const taken = (c: FoundCategory, child: string) => !changed.has(keyOf(c, child));
  const chosen: ChosenCategory[] = [
    ...groups.map((c) => ({ name: c.name, kind: c.kind, children: missing(c).filter((h) => taken(c, h.name)).map((h) => h.name) })).filter((c) => c.children.length),
    ...alone.filter((c) => changed.has(keyOf(c))).map((c) => ({ name: c.name, kind: c.kind, children: [] })),
  ];
  const count = chosen.reduce((n, c) => n + (c.children.length || 1), 0);

  if (!groups.length && !alone.length) {
    return (
      <div className="empty">
        <p>Keel ya tiene todas las categorías de ese archivo.</p>
        <button type="button" className="button strong" onClick={onDone}>
          {hasNext ? "Seguir" : "Listo"}
        </button>
      </div>
    );
  }
  return (
    <section className="found-categories">
      <h2>Categorías de Cashew</h2>
      <p className="muted">Solo entran las categorías. Los movimientos de Cashew no se importan.</p>
      {groups.map((c) => (
        <fieldset key={keyOf(c)}>
          <legend>{c.name}</legend>
          {c.inside && missing(c).some((h) => taken(c, h.name)) && (
            <p className="muted">
              Saldrá de {c.inside} y será una categoría principal. Sus movimientos no cambian.
            </p>
          )}
          {!c.exists && <p className="muted">También se crea esta categoría principal.</p>}
          {missing(c).map((h) => (
            <label key={h.name} className="check">
              <input type="checkbox" checked={taken(c, h.name)} onChange={() => toggle(keyOf(c, h.name))} />
              {h.name}
            </label>
          ))}
        </fieldset>
      ))}
      {alone.length > 0 && (
        <details>
          <summary>Otras sin subcategorías ({alone.length})</summary>
          {alone.map((c) => (
            <label key={keyOf(c)} className="check">
              <input type="checkbox" checked={changed.has(keyOf(c))} onChange={() => toggle(keyOf(c))} />
              {c.name}
              {c.kind === "income" && <span className="muted">Ingreso</span>}
            </label>
          ))}
        </details>
      )}
      {save.isError && (
        <p className="error" role="alert">
          {messageOf(save.error)}
        </p>
      )}
      <div className="actions">
        <button
          type="button"
          className="button strong"
          disabled={!count || save.isPending}
          onClick={() =>
            save.mutate(chosen, {
              onSuccess(d) {
                notify(`${pluralize(d.created, "categoría")} en Keel`);
                onDone();
              },
            })
          }
        >
          {save.isPending ? "Creando…" : count ? `Crear ${pluralize(count, "categoría")}` : "Elige alguna"}
        </button>
        {hasNext && (
          <button type="button" className="button" onClick={onDone}>
            Seguir sin crearlas
          </button>
        )}
      </div>
    </section>
  );
}
