import { useState } from "react";
import type { ImportRecord } from "../../../api/types/ImportRecord";
import { dayOf } from "../../../shared/lib/dates.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useImports } from "../facades/imports.ts";
import { useUndoImport } from "../facades/review.ts";
import { createdBy } from "../model/platforms.ts";

/** What was imported before, to take it back. */
export function ImportHistory() {
  const q = useImports();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  if (!q.data.length) return null;
  return (
    <section className="history">
      <h2>Importaciones anteriores</h2>
      <ul>
        {q.data.map((i) => (
          <PastImport key={i.id} i={i} />
        ))}
      </ul>
    </section>
  );
}

function PastImport({ i }: { i: ImportRecord }) {
  const [confirming, setConfirming] = useState(false);
  const undo = useUndoImport(i.id);
  const howMany = createdBy(i);
  return (
    <li className="line">
      <span>
        {i.file}
        <span className="status muted">
          <Day date={dayOf(i.created_at)} />. {i.undone ? "Deshecha." : `${howMany ? `Creó ${howMany}` : "No creó movimientos"}.`}
        </span>
      </span>
      {!i.undone && !confirming && (
        <button type="button" className="button quiet" aria-label={`Deshacer la importación de ${i.file}`} onClick={() => setConfirming(true)}>
          Deshacer
        </button>
      )}
      {confirming && !i.undone && (
        <div className="confirm">
          <p>{howMany ? `Se eliminan ${howMany}` : "Se quita"} y todo lo que creó esta importación. Antes se guarda una copia.</p>
          <div className="actions">
            <button
              type="button"
              className="button danger"
              disabled={undo.isPending}
              onClick={() =>
                undo.mutate(undefined, {
                  onSuccess: (d) => notify(d.kept.length ? `Importación deshecha. Quedan en uso: ${d.kept.join(", ")}` : "Importación deshecha"),
                  onError: notifyError,
                })
              }
            >
              {undo.isPending ? "Deshaciendo…" : "Deshacer importación"}
            </button>
            <button type="button" className="button" onClick={() => setConfirming(false)}>
              Conservar
            </button>
          </div>
        </div>
      )}
    </li>
  );
}
