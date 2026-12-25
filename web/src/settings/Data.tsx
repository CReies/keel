import { useState } from "react";
import { request } from "../api/client.ts";
import { useBackups, useWrite } from "../api/queries.ts";
import type { BackupFile } from "../api/types/BackupFile";
import type { BatchResult } from "../api/types/BatchResult";
import { dayOf, shortDate, timeOf } from "../shared/dates.ts";
import { Link } from "../shared/route.tsx";
import { Sheet } from "../shared/Sheet.tsx";
import { notify, notifyError } from "../shared/toasts.tsx";
import { Failure, Loading } from "../shared/ui.tsx";
import { exportPath } from "../transactions/model.ts";

export function Data() {
  return (
    <>
      <section>
        <h2>Importar</h2>
        <p className="muted">Extractos en PDF, tu historial de Actual o el CSV de un banco.</p>
        <Link className="button" href="/importar">
          Importar movimientos
        </Link>
      </section>
      <section>
        <h2>Exportar</h2>
        <p className="muted">
          Todos tus movimientos en un CSV para Excel u otra hoja de cálculo. Para exportar solo una parte, usa los filtros de Movimientos.
        </p>
        <a className="button" href={exportPath({})} download>
          Exportar movimientos
        </a>
      </section>
      <Backups />
      <DeleteAll />
    </>
  );
}

/** Asks twice: once to explain what goes and what stays, and once more before doing it. */
function DeleteAll() {
  const [step, setStep] = useState<"closed" | "explained" | "sure">("closed");
  const remove = useWrite(() => request<BatchResult>("POST", "/transactions/delete-all"));
  const close = () => setStep("closed");
  function confirm() {
    remove.mutate(undefined, {
      onSuccess({ applied }) {
        close();
        notify(applied === 1 ? "1 movimiento eliminado" : `${applied} movimientos eliminados`);
      },
      onError: notifyError,
    });
  }
  return (
    <section>
      <h2>Empezar de cero</h2>
      <p className="muted">Elimina todos tus movimientos. Tus cuentas quedan con su saldo inicial.</p>
      <button type="button" className="button danger" onClick={() => setStep("explained")}>
        Eliminar todos los movimientos
      </button>
      <Sheet title={step === "sure" ? "¿Seguro?" : "Eliminar todos los movimientos"} open={step !== "closed"} onClose={close}>
        {step === "sure" ? (
          <>
            <p>No se puede deshacer desde aquí.</p>
            <button type="button" className="button danger" disabled={remove.isPending} onClick={confirm}>
              {remove.isPending ? "Eliminando…" : "Sí, eliminar todos"}
            </button>
          </>
        ) : (
          <>
            <p>
              Se eliminan todos los movimientos de todas tus cuentas. Se conservan las cuentas y sus saldos iniciales, las categorías, los presupuestos, los objetivos y los programados. Antes se guarda una copia de seguridad.
            </p>
            <button type="button" className="button" onClick={() => setStep("sure")}>
              Continuar
            </button>
          </>
        )}
      </Sheet>
    </section>
  );
}

const inMegabytes = new Intl.NumberFormat("es-CO", { maximumFractionDigits: 1 });

const backupPath = (r: BackupFile) => `/api/backups/${encodeURIComponent(r.name)}`;

function Backups() {
  const q = useBackups();
  const copy = useWrite(() => request<BackupFile[]>("POST", "/backups"));
  const when = (r: BackupFile) => `${shortDate(dayOf(r.created_at))}, ${timeOf(r.created_at)}`;
  return (
    <section>
      <h2>Copias de seguridad</h2>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <>
          <p className="muted">
            Cada copia tiene todas tus finanzas y sirve para restaurarlas en otra instalación. Se guarda una cada día y otra antes de cada importación. {q.data[0] ? `Última: ${when(q.data[0])}` : "Aún no hay ninguna."}
          </p>
          <button
            type="button"
            className="button"
            disabled={copy.isPending}
            onClick={() => copy.mutate(undefined, { onSuccess: () => notify("Copia guardada"), onError: notifyError })}
          >
            {copy.isPending ? "Copiando…" : "Copiar ahora"}
          </button>
          {q.data[0] && (
            <a className="button quiet" href={backupPath(q.data[0])} download>
              Descargar la última
            </a>
          )}
          {q.data.length > 0 && (
            <details className="backups">
              <summary>Ver copias ({q.data.length})</summary>
              <ul>
                {q.data.map((r) => (
                  <li key={r.name} className="line">
                    <span>
                      {when(r)}
                      <span className="status muted">
                        {r.name.startsWith("before-import") ? "Antes de importar. " : r.name.startsWith("before-undo") ? "Antes de deshacer. " : r.name.startsWith("before-delete-all") ? "Antes de eliminar todo. " : ""}
                        {inMegabytes.format(r.bytes / 1e6)} MB
                      </span>
                    </span>
                    <a className="button quiet" href={backupPath(r)} download aria-label={`Descargar la copia del ${when(r)}`}>
                      Descargar
                    </a>
                  </li>
                ))}
              </ul>
            </details>
          )}
        </>
      )}
    </section>
  );
}

