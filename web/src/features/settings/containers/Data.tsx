import { useState } from "react";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useBackups, useStartOver, useCreateBackup } from "../facades/backups.ts";
import type { BackupFile } from "../../../api/types/settings/BackupFile";
import { isLocal } from "../../../shared/lib/edition.ts";
import { dayOf, shortDate, timeOf } from "../../../shared/lib/dates.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { exportPath } from "../../transactions/model/transactions.ts";
import { Copies, Devices } from "./rare.tsx";
import { localNumber } from "../../../shared/lib/money/money.ts";
import { tr } from "../../../shared/language/tr.ts";

export function Data() {
  return (
    <>
      <section>
        <h2>{tr("Importar")}</h2>
        <p className="muted">{tr("Extractos en PDF, tu historial de Actual o el CSV de cualquier banco.")}</p>
        <Link className="button" href="/importar">
          {tr("Importar movimientos")}
        </Link>
      </section>
      <section>
        <h2>{tr("Exportar")}</h2>
        <p className="muted">
          {tr("Todos tus movimientos en un CSV para Excel u otra hoja de cálculo. Para exportar solo una parte, usa los filtros de Movimientos.")}
        </p>
        <a className="button" href={exportPath({})} download>
          {tr("Exportar movimientos")}
        </a>
      </section>
      {isLocal ? (
        <>
          <Devices />
          <Copies />
        </>
      ) : (
        <Backups />
      )}
      <StartOver />
    </>
  );
}

/** Asks twice: once to explain what goes and what stays, and once more before doing it. */
function StartOver() {
  const [step, setStep] = useState<"closed" | "explained" | "sure">("closed");
  const remove = useStartOver();
  const close = () => setStep("closed");
  function confirm() {
    remove.mutate(undefined, {
      onSuccess() {
        close();
        notify(tr("Todo eliminado"));
      },
      onError: notifyError,
    });
  }
  return (
    <section>
      <h2>{tr("Empezar de cero")}</h2>
      <p className="muted">{tr("Deja Keel como recién instalado, para volver a importar tus datos.")}</p>
      <button type="button" className="button danger" onClick={() => setStep("explained")}>
        {tr("Eliminar todo")}
      </button>
      <Sheet title={step === "sure" ? tr("¿Seguro?") : tr("Eliminar todo")} open={step !== "closed"} onClose={close}>
        {step === "sure" ? (
          <>
            <p>{tr("No se puede deshacer desde aquí.")}</p>
            <button type="button" className="button danger" disabled={remove.isPending} onClick={confirm}>
              {remove.isPending ? tr("Eliminando…") : tr("Sí, eliminar todo")}
            </button>
          </>
        ) : (
          <>
            <p>
              {tr("Se eliminan las cuentas y sus saldos, los movimientos, las tarjetas, los programados, las inversiones, los objetivos, los presupuestos, los préstamos, lo importado y las conversaciones con el Banker. Las categorías vuelven a las iniciales.")}
            </p>
            <p>{isLocal ? tr("Se conservan tu país y la apariencia. Antes se guarda una copia, que puedes descargar en esta pantalla.") : tr("Se conservan tu contraseña, tus dispositivos, la apariencia y la configuración del Banker. Antes se guarda una copia de seguridad.")}</p>
            <button type="button" className="button" onClick={() => setStep("sure")}>
              {tr("Continuar")}
            </button>
          </>
        )}
      </Sheet>
    </section>
  );
}


const backupPath = (r: BackupFile) => `/api/backups/${encodeURIComponent(r.name)}`;

function backupReason(name: string) {
  if (name.startsWith("before-import")) return `${tr("Antes de importar.")} `;
  if (name.startsWith("before-undo")) return `${tr("Antes de deshacer.")} `;
  if (name.startsWith("before-delete-all")) return `${tr("Antes de eliminar todo.")} `;
  return "";
}

function Backups() {
  const q = useBackups();
  const copy = useCreateBackup();
  const when = (r: BackupFile) => `${shortDate(dayOf(r.created_at))}, ${timeOf(r.created_at)}`;
  return (
    <section>
      <h2>{tr("Copias de seguridad")}</h2>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <>
          <p className="muted">
            {tr("Cada copia tiene todas tus finanzas y sirve para restaurarlas en otra instalación. Se guarda una cada día y otra antes de cada importación.")}{" "}
            {q.data[0] ? tr("Última: {when}", { when: when(q.data[0]) }) : tr("Aún no hay ninguna.")}
          </p>
          <button
            type="button"
            className="button"
            disabled={copy.isPending}
            onClick={() => copy.mutate(undefined, { onSuccess: () => notify(tr("Copia guardada")), onError: notifyError })}
          >
            {copy.isPending ? tr("Copiando…") : tr("Copiar ahora")}
          </button>
          {q.data[0] && (
            <a className="button quiet" href={backupPath(q.data[0])} download>
              {tr("Descargar la última")}
            </a>
          )}
          {q.data.length > 0 && (
            <details className="backups">
              <summary>{tr("Ver copias ({length})", { length: q.data.length })}</summary>
              <ul>
                {q.data.map((r) => (
                  <li key={r.name} className="line">
                    <span>
                      {when(r)}
                      <span className="status muted">
                        {tr("{backupReason}{number} MB", { backupReason: backupReason(r.name), number: localNumber(r.bytes / 1e6) })}
                      </span>
                    </span>
                    <a className="button quiet" href={backupPath(r)} download aria-label={tr("Descargar la copia del {when}", { when: when(r) })}>
                      {tr("Descargar")}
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
