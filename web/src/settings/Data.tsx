import { request } from "../infrastructure/http/client.ts";
import { useBackups } from "../features/settings/facades/backups.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { BackupFile } from "../api/types/BackupFile";
import { dayOf, shortDate, timeOf } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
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
    </>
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
                        {r.name.startsWith("before-import") ? "Antes de importar. " : r.name.startsWith("before-undo") ? "Antes de deshacer. " : ""}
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

