import { useState } from "react";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { request } from "../infrastructure/http/client.ts";
import { useBackups } from "../features/settings/facades/backups.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { BackupFile } from "../api/types/BackupFile";
import { dayOf, shortDate, timeOf } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { exportPath } from "../features/transactions/model/transactions.ts";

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
      <StartOver />
    </>
  );
}

/** Asks twice: once to explain what goes and what stays, and once more before doing it. */
function StartOver() {
  const [step, setStep] = useState<"closed" | "explained" | "sure">("closed");
  const remove = useWrite(() => request("POST", "/start-over"));
  const close = () => setStep("closed");
  function confirm() {
    remove.mutate(undefined, {
      onSuccess() {
        close();
        notify("Todo eliminado");
      },
      onError: notifyError,
    });
  }
  return (
    <section>
      <h2>Empezar de cero</h2>
      <p className="muted">Deja Keel como recién instalado, para volver a importar tus datos.</p>
      <button type="button" className="button danger" onClick={() => setStep("explained")}>
        Eliminar todo
      </button>
      <Sheet title={step === "sure" ? "¿Seguro?" : "Eliminar todo"} open={step !== "closed"} onClose={close}>
        {step === "sure" ? (
          <>
            <p>No se puede deshacer desde aquí.</p>
            <button type="button" className="button danger" disabled={remove.isPending} onClick={confirm}>
              {remove.isPending ? "Eliminando…" : "Sí, eliminar todo"}
            </button>
          </>
        ) : (
          <>
            <p>
              Se eliminan las cuentas y sus saldos, los movimientos, las tarjetas, los programados, las inversiones, los objetivos, los presupuestos, los préstamos, lo importado y las conversaciones con el Banker. Las categorías vuelven a las iniciales.
            </p>
            <p>Se conservan tu contraseña, tus dispositivos, la apariencia y la configuración del Banker. Antes se guarda una copia de seguridad.</p>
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

function backupReason(name: string) {
  if (name.startsWith("before-import")) return "Antes de importar. ";
  if (name.startsWith("before-undo")) return "Antes de deshacer. ";
  if (name.startsWith("before-delete-all")) return "Antes de eliminar todo. ";
  return "";
}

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
                        {backupReason(r.name)}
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
