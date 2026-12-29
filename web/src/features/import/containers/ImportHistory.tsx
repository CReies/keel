import { useState } from "react";
import type { ImportRecord } from "../../../api/types/import/ImportRecord";
import { dayOf } from "../../../shared/lib/dates.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useImports } from "../facades/imports.ts";
import { useUndoImport } from "../facades/review.ts";
import { createdBy } from "../model/platforms.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What was imported before, to take it back. */
export function ImportHistory() {
  const q = useImports();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  if (!q.data.length) return null;
  return (
    <section className="history">
      <h2>{tr("Importaciones anteriores")}</h2>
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
          <Day date={dayOf(i.created_at)} />. {i.undone ? tr("Deshecha.") : `${howMany ? tr("Creó {howMany}", { howMany }) : tr("No creó movimientos")}.`}
        </span>
      </span>
      {!i.undone && !confirming && (
        <button type="button" className="button quiet" aria-label={tr("Deshacer la importación de {file}", { file: i.file })} onClick={() => setConfirming(true)}>
          {tr("Deshacer")}
        </button>
      )}
      {confirming && !i.undone && (
        <div className="confirm">
          <p>{howMany ? tr("Se eliminan {count} y todo lo que creó esta importación.", { count: howMany }) : tr("Se quita todo lo que creó esta importación.")}{" "}
            {tr("Antes se guarda una copia.")}</p>
          <div className="actions">
            <button
              type="button"
              className="button danger"
              disabled={undo.isPending}
              onClick={() =>
                undo.mutate(undefined, {
                  onSuccess: (d) => notify(d.kept.length ? tr("Importación deshecha. Quedan en uso: {join}", { join: d.kept.join(", ") }) : tr("Importación deshecha")),
                  onError: notifyError,
                })
              }
            >
              {undo.isPending ? tr("Deshaciendo…") : tr("Deshacer importación")}
            </button>
            <button type="button" className="button" onClick={() => setConfirming(false)}>
              {tr("Conservar")}
            </button>
          </div>
        </div>
      )}
    </li>
  );
}
