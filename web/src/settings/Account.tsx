import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useSession } from "../features/session/facades/session.ts";
import { useSessions } from "../features/session/facades/devices.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Device } from "../api/types/Device";
import type { PasswordInput } from "../api/types/PasswordInput";
import type { Person } from "../api/types/Person";
import type { SessionStatus } from "../api/types/SessionStatus";
import type { UserInput } from "../api/types/UserInput";
import { useOutbox } from "../infrastructure/offline/outbox.ts";
import { dayName, dayOf } from "../shared/lib/dates.ts";
import { done, tick } from "../shared/lib/haptics.ts";
import { BROWSER, Icon, PHONE } from "../shared/ui/elements/Icon.tsx";
import { pluralize } from "../shared/lib/money.ts";
import { MIN_PASSWORD, PasswordField } from "../shared/ui/blocks/PasswordField.tsx";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";

export function Account() {
  const user = useSession().data?.user;
  const [changing, setChanging] = useState(0);
  const [open, setOpen] = useState(false);
  if (!user) return <Loading />;
  return (
    <>
      <Name user={user} />
      <section>
        <h2>Contraseña</h2>
        <button
          type="button"
          className="button"
          onClick={() => {
            setChanging(changing + 1);
            setOpen(true);
          }}
        >
          Cambiar la contraseña
        </button>
        <Sheet title="Cambiar la contraseña" open={open} onClose={() => setOpen(false)}>
          <Password key={changing} user={user} onDone={() => setOpen(false)} />
        </Sheet>
      </section>
      <Sessions />
      <Leave />
    </>
  );
}

function Name({ user }: { user: Person }) {
  const [name, setName] = useState(user.name);
  const save = useWrite((d: UserInput) => request<Person>("PUT", "/me", d));
  const changed = name.trim() !== user.name;
  function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!changed || !name.trim()) return;
    save.mutate(
      { name },
      {
        onSuccess(p) {
          setName(p.name);
          done();
          notify(`Ahora entras como «${p.name}»`);
        },
      },
    );
  }
  return (
    <section>
      <form className="form user-name" onSubmit={onSubmit}>
        <Field label="Usuario" error={save.isError ? messageOf(save.error) : undefined} help={user.admin ? "Con este nombre entras a Keel. Tú lo administras." : "Con este nombre entras a Keel."}>
          {(a) => (
            <span className="with-button">
              <input {...a} required maxLength={40} value={name} autoComplete="username" autoCapitalize="none" spellCheck={false} onChange={(e) => setName(e.target.value)} />
              {changed && (
                <button className="button" disabled={save.isPending || !name.trim()}>
                  {save.isPending ? "Guardando…" : "Guardar"}
                </button>
              )}
            </span>
          )}
        </Field>
      </form>
    </section>
  );
}

function Password({ user, onDone }: { user: Person; onDone: () => void }) {
  const [current, setCurrent] = useState("");
  const [password, setPassword] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: PasswordInput) => request<Device[]>("PUT", "/me/password", d));
  const wrong = save.error && "code" in save.error && save.error.code === "wrong_password";
  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!current || password.length < MIN_PASSWORD) return;
    save.mutate(
      { current, password },
      {
        onSuccess() {
          done();
          onDone();
          notify("Contraseña cambiada");
        },
      },
    );
  }
  return (
    <form className="form" onSubmit={onSubmit} noValidate>
      {/* So that the password manager updates the right one. */}
      <input type="text" name="username" autoComplete="username" value={user.name} readOnly hidden />
      <PasswordField
        label="Contraseña actual"
        value={current}
        onChange={setCurrent}
        error={submitted && !current ? "Escribe la que usas hoy." : wrong ? "Esa no es tu contraseña actual." : undefined}
      />
      <PasswordField
        label="Contraseña nueva"
        value={password}
        onChange={setPassword}
        fresh
        error={submitted && password.length < MIN_PASSWORD ? `Le faltan caracteres: mínimo ${MIN_PASSWORD}.` : undefined}
        help={`Mínimo ${MIN_PASSWORD} caracteres.`}
      />
      <p className="muted">Se cierran tus demás sesiones: en esos celulares y navegadores tendrás que entrar de nuevo.</p>
      <footer className="sheet-foot">
        {save.isError && !wrong && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Cambiando…" : "Cambiar la contraseña"}
        </button>
      </footer>
    </form>
  );
}

function Sessions() {
  const q = useSessions();
  const close = useWrite((d: Device) => request<Device[]>("DELETE", `/sessions/${d.id}`));
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  // The one in use, first.
  const list = q.data.toSorted((a, b) => Number(b.current) - Number(a.current));
  return (
    <section>
      <h2>Dónde está abierta tu cuenta</h2>
      <ul className="item-list">
        {list.map((d) => {
          const name = d.name || "Navegador";
          return (
            <li key={d.id} className="item">
              <Icon d={d.app ? PHONE : BROWSER} />
              <span className="item-text">
                {name}
                <span className="status muted">{d.current ? "Esta sesión" : `${d.app ? "App de Android. " : ""}Último uso: ${dayName(dayOf(d.seen_at)).toLowerCase()}`}</span>
              </span>
              {!d.current && (
                <button
                  type="button"
                  className="button quiet"
                  disabled={close.isPending}
                  aria-label={`Cerrar la sesión de ${name}`}
                  onClick={() => {
                    tick();
                    close.mutate(d, { onSuccess: () => notify("Sesión cerrada"), onError: notifyError });
                  }}
                >
                  Cerrar
                </button>
              )}
            </li>
          );
        })}
      </ul>
      <p className="muted">Si pierdes un celular, cierra aquí su sesión: cuando se conecte, borra lo que tenía guardado y pide la contraseña.</p>
    </section>
  );
}

function Leave() {
  const waiting = useOutbox().filter((q) => !q.discarded).length;
  const logout = useWrite(() => request<SessionStatus>("DELETE", "/session"));
  return (
    <section>
      {waiting > 0 && (
        <p>
          Tienes {pluralize(waiting, "movimiento")} por enviar. Si cierras sesión, {waiting === 1 ? "se queda" : "se quedan"} en este dispositivo y solo {waiting === 1 ? "se envía" : "se envían"} cuando vuelvas a entrar tú.
        </p>
      )}
      <button
        type="button"
        className="button"
        disabled={logout.isPending}
        onClick={() => {
          tick();
          logout.mutate(undefined, { onError: notifyError });
        }}
      >
        Cerrar sesión
      </button>
    </section>
  );
}
