import { RecordBody, titleOf } from "./RecordSheet.tsx";
import { useRecordingBeside } from "./useRecording.ts";
import { tr } from "../../../shared/language/tr.ts";

/** The form of the transactions beside the page, when there is room for both. */
export function RecordPanel() {
  const r = useRecordingBeside();
  if (!r.docked) return null;
  return (
    <aside className="panel" aria-labelledby="t-panel">
      <header className="sheet-head">
        <h2 id="t-panel" className="sheet-title">
          {titleOf(r.shown)}
        </h2>
        {r.open && (
          <button type="button" className="button quiet" onClick={r.onClose}>
            {tr("Cerrar")}
          </button>
        )}
      </header>
      {r.asking && (
        <div className="change-notice" role="alertdialog" aria-labelledby="t-unsaved">
          <p id="t-unsaved">{tr("Tienes cambios sin guardar.")}</p>
          <div className="actions">
            <button type="button" className="button" ref={focusIt} onClick={r.keep}>
              {tr("Seguir editando")}
            </button>
            <button type="button" className="button danger" onClick={r.discard}>
              {tr("Descartar")}
            </button>
          </div>
        </div>
      )}
      <div className="sheet-body">
        <RecordBody recording={r} />
      </div>
    </aside>
  );
}

const focusIt = (e: HTMLElement | null) => e?.focus();
