import { useState, type FormEvent } from "react";
import { messageOf, request } from "../api/client.ts";
import { useCategories, useWrite, useBackups, useDevices } from "../api/queries.ts";
import type { Category } from "../api/types/Category";
import type { SessionStatus } from "../api/types/SessionStatus";
import type { BackupFile } from "../api/types/BackupFile";
import type { Device } from "../api/types/Device";
import type { CategoryKind } from "../api/types/CategoryKind";
import { THEMES, setAmountVisibility, setTheme, useAmountVisibility, useTheme } from "../shared/store.ts";
import { notify, notifyError } from "../shared/toasts.tsx";
import { dayOf, shortDate, timeOf } from "../shared/dates.ts";
import { Sheet } from "../shared/Sheet.tsx";
import { newId } from "../shared/id.ts";
import { Field, Loading, Failure } from "../shared/ui.tsx";
import { Link } from "../shared/route.tsx";
import { exportPath } from "../transactions/model.ts";
import { useOutbox } from "../offline/outbox.ts";
import { OfflineStatus } from "../offline/ui.tsx";

const THEME_NAME = { system: "Automático", light: "Claro", dark: "Oscuro" };

export function Settings() {
  const theme = useTheme();
  const hidden = useAmountVisibility() === "hidden";
  const waiting = useOutbox().length;
  const logout = useWrite(() => request<SessionStatus>("DELETE", "/session"));
  return (
    <>
      <header className="head">
        <h1>Ajustes</h1>
      </header>
      <div className="settings">
        <div>
        <section>
          <h2>Este dispositivo</h2>
          <fieldset className="segment">
            <legend>Tema</legend>
            {THEMES.map((t) => (
              <label key={t}>
                <input type="radio" name="theme" checked={theme === t} onChange={() => setTheme(t)} />
                <span>{THEME_NAME[t]}</span>
              </label>
            ))}
          </fieldset>
          <label className="check">
            <input type="checkbox" checked={hidden} onChange={(e) => setAmountVisibility(e.target.checked ? "hidden" : "visible")} />
            Ocultar los montos
          </label>
          <OfflineStatus />
          {waiting > 0 && <p className="error">Antes de cerrar sesión, envía o descarta lo que está por enviar en Movimientos.</p>}
          <button type="button" className="button" disabled={logout.isPending || waiting > 0} onClick={() => logout.mutate(undefined, { onError: notifyError })}>
            Cerrar sesión
          </button>
        </section>
        <Devices />
        <section>
          <h2>Banker</h2>
          <p className="muted">El asistente que registra lo que le cuentas y responde sobre tus finanzas: proveedor, clave, tope mensual y conversaciones.</p>
          <Link className="button" href="/asistente">
            Configurar el Banker
          </Link>
        </section>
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
        </div>
        <Categories />
      </div>
    </>
  );
}

/** Only if there is one: without the app there is nothing to say. */
function Devices() {
  const { data } = useDevices();
  const revoke = useWrite((d: Device) => request<Device[]>("DELETE", `/devices/${d.id}`));
  if (!data?.length) return null;
  return (
    <section>
      <h2>Celulares con la app</h2>
      <p className="muted">Si pierdes uno, cierra aquí su sesión: la próxima vez que se conecte, borra lo que tenía guardado y pide la contraseña.</p>
      <ul>
        {data.map((d) => (
          <li key={d.id} className="line">
            <span>
              {d.name}
              <span className="status muted">Último uso: {shortDate(dayOf(d.seen_at))}</span>
            </span>
            <button
              type="button"
              className="button quiet"
              disabled={revoke.isPending}
              aria-label={`Cerrar la sesión de ${d.name}`}
              onClick={() => revoke.mutate(d, { onSuccess: () => notify("Sesión cerrada"), onError: notifyError })}
            >
              Cerrar sesión
            </button>
          </li>
        ))}
      </ul>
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
            Cada copia tiene todo lo que hay en Keel y sirve para restaurarlo en otra instalación. Se guarda una cada día y otra antes de cada importación. {q.data[0] ? `Última: ${when(q.data[0])}` : "Aún no hay ninguna."}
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

type Editing = { key: string; category?: Category };

function Categories() {
  const q = useCategories();
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState<Editing>({ key: "" });
  const openSheet = (category?: Category) => {
    setCurrent({ key: newId(), ...(category && { category }) });
    setOpen(true);
  };
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const list = (kind: CategoryKind) => {
    const button = (c: Category) =>
      c.system ? (
        <span className="muted">{c.name}</span>
      ) : (
        <button type="button" className="link" onClick={() => openSheet(c)}>
          {c.name}
          {c.archived && <span className="muted"> (archivada)</span>}
        </button>
      );
    return (
      <ul className="tree">
        {q.data
          .filter((c) => c.kind === kind && !c.parent_id)
          .map((c) => (
            <li key={c.id}>
              {button(c)}
              <ul>
                {q.data
                  .filter((h) => h.parent_id === c.id)
                  .map((h) => (
                    <li key={h.id}>{button(h)}</li>
                  ))}
              </ul>
            </li>
          ))}
      </ul>
    );
  };
  return (
    <section>
      <header className="head">
        <h2>Categorías</h2>
        <button type="button" className="button" onClick={() => openSheet()}>
          Agregar categoría
        </button>
      </header>
      <h3>Gastos</h3>
      {list("expense")}
      <h3>Ingresos</h3>
      {list("income")}
      <Sheet title={current.category ? "Editar categoría" : "Agregar categoría"} open={open} onClose={() => setOpen(false)}>
        <EditForm key={current.key} category={current.category} all={q.data} onDone={() => setOpen(false)} />
      </Sheet>
    </section>
  );
}

function EditForm({ category, all, onDone }: { category: Category | undefined; all: Category[]; onDone: () => void }) {
  const [name, setName] = useState(category?.name ?? "");
  const [kind, setKind] = useState<CategoryKind>("expense");
  const [parent, setParent] = useState(category?.parent_id ?? "");
  const hasChildren = all.some((c) => c.parent_id === category?.id);
  const parents = all.filter((c) => c.kind === (category?.kind ?? kind) && !c.parent_id && c.id !== category?.id && (!c.archived || c.id === parent));
  const moved = category !== undefined && parent !== (category.parent_id ?? "");
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((archived: boolean) =>
    category
      ? request<Category>("PUT", `/categories/${category.id}`, { name, archived, place: { parent_id: parent || null } })
      : request<Category>("POST", "/categories", { name, kind, parent_id: parent || null }),
  );
  const error = name.trim() ? undefined : "Escribe el nombre de la categoría.";
  const send = (archived: boolean, notice: string) =>
    save.mutate(archived, {
      onSuccess() {
        onDone();
        notify(notice);
      },
    });
  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!error) send(category?.archived ?? false, "Categoría guardada");
  }
  return (
    <form className="form" onSubmit={onSubmit} noValidate>
      <Field label="Nombre" error={submitted ? error : undefined}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className={category ? undefined : "pair"}>
        {!category && (
          <Field label="Tipo">
            {(a) => (
              <select
                {...a}
                value={kind}
                onChange={(e) => {
                  setKind(e.target.value as CategoryKind);
                  setParent("");
                }}
              >
                <option value="expense">Gasto</option>
                <option value="income">Ingreso</option>
              </select>
            )}
          </Field>
        )}
        <Field label="Dentro de" help={hasChildren ? "Tiene subcategorías: para ponerla dentro de otra, muévelas antes." : moved ? "Sus movimientos y saldos no cambian. Los gráficos y presupuestos de los meses anteriores también la muestran en su nuevo lugar." : undefined}>
          {(a) => (
            <select {...a} value={parent} disabled={hasChildren} onChange={(e) => setParent(e.target.value)}>
              <option value="">Ninguna, es principal</option>
              {parents.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Guardar categoría"}
        </button>
        {category && (
          <button
            type="button"
            className="button quiet"
            disabled={save.isPending}
            onClick={() => send(!category.archived, category.archived ? "Categoría reactivada" : "Categoría archivada")}
          >
            {category.archived ? "Reactivar categoría" : "Archivar categoría"}
          </button>
        )}
      </footer>
    </form>
  );
}
