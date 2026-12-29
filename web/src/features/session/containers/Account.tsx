import { useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { useSession, useChangePerson, useChangePassword, useSignOut } from "../facades/session.ts";
import { useSessions, useCloseDevice } from "../facades/devices.ts";
import type { Person } from "../../../api/types/session/Person";
import { useOutbox } from "../../transactions/facades/pending.ts";
import { dayName, dayOf } from "../../../shared/lib/dates.ts";
import { done, tick } from "../../../shared/lib/device/haptics.ts";
import { BROWSER, Icon, PHONE } from "../../../shared/ui/elements/Icon.tsx";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { MIN_PASSWORD, PasswordField } from "../../../shared/ui/blocks/PasswordField.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function Account() {
  const user = useSession().data?.user;
  const [changing, setChanging] = useState(0);
  const [open, setOpen] = useState(false);
  if (!user) return <Loading />;
  return (
    <>
      <Name user={user} />
      <section>
        <h2>{tr("Contraseña")}</h2>
        <button
          type="button"
          className="button"
          onClick={() => {
            setChanging(changing + 1);
            setOpen(true);
          }}
        >
          {tr("Cambiar la contraseña")}
        </button>
        <Sheet title={tr("Cambiar la contraseña")} open={open} onClose={() => setOpen(false)}>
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
  const save = useChangePerson();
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
          notify(tr("Ahora entras como «{name}»", { name: p.name }));
        },
      },
    );
  }
  return (
    <section>
      <form className="form user-name" onSubmit={onSubmit}>
        <Field label={tr("Usuario")} error={save.isError ? messageOf(save.error) : undefined} help={user.admin ? tr("Con este nombre entras a Keel. Tú lo administras.") : tr("Con este nombre entras a Keel.")}>
          {(a) => (
            <span className="with-button">
              <input {...a} required maxLength={40} value={name} autoComplete="username" autoCapitalize="none" spellCheck={false} onChange={(e) => setName(e.target.value)} />
              {changed && (
                <button className="button" disabled={save.isPending || !name.trim()}>
                  {save.isPending ? tr("Guardando…") : tr("Guardar")}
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
  const save = useChangePassword();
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
          notify(tr("Contraseña cambiada"));
        },
      },
    );
  }
  return (
    <form className="form" onSubmit={onSubmit} noValidate>
      {/* So that the password manager updates the right one. */}
      <input type="text" name="username" autoComplete="username" value={user.name} readOnly hidden />
      <PasswordField
        label={tr("Contraseña actual")}
        value={current}
        onChange={setCurrent}
        error={submitted && !current ? tr("Escribe la que usas hoy.") : wrong ? tr("Esa no es tu contraseña actual.") : undefined}
      />
      <PasswordField
        label={tr("Contraseña nueva")}
        value={password}
        onChange={setPassword}
        fresh
        error={submitted && password.length < MIN_PASSWORD ? tr("Le faltan caracteres: mínimo {MIN_PASSWORD}.", { MIN_PASSWORD }) : undefined}
        help={tr("Mínimo {MIN_PASSWORD} caracteres.", { MIN_PASSWORD })}
      />
      <p className="muted">{tr("Se cierran tus demás sesiones: en esos celulares y navegadores tendrás que entrar de nuevo.")}</p>
      <footer className="sheet-foot">
        {save.isError && !wrong && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? tr("Cambiando…") : tr("Cambiar la contraseña")}
        </button>
      </footer>
    </form>
  );
}

function Sessions() {
  const q = useSessions();
  const close = useCloseDevice();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  // The one in use, first.
  const list = q.data.toSorted((a, b) => Number(b.current) - Number(a.current));
  return (
    <section>
      <h2>{tr("Dónde está abierta tu cuenta")}</h2>
      <ul className="item-list">
        {list.map((d) => {
          const name = d.name || tr("Navegador");
          return (
            <li key={d.id} className="item">
              <Icon d={d.app ? PHONE : BROWSER} />
              <span className="item-text">
                {name}
                <span className="status muted">{d.current ? tr("Esta sesión") : [d.app && tr("App de Android."), tr("Último uso: {day}", { day: dayName(dayOf(d.seen_at)).toLowerCase() })].filter(Boolean).join(" ")}</span>
              </span>
              {!d.current && (
                <button
                  type="button"
                  className="button quiet"
                  disabled={close.isPending}
                  aria-label={tr("Cerrar la sesión de {name}", { name })}
                  onClick={() => {
                    tick();
                    close.mutate(d, { onSuccess: () => notify(tr("Sesión cerrada")), onError: notifyError });
                  }}
                >
                  {tr("Cerrar")}
                </button>
              )}
            </li>
          );
        })}
      </ul>
      <p className="muted">{tr("Si pierdes un celular, cierra aquí su sesión: cuando se conecte, borra lo que tenía guardado y pide la contraseña.")}</p>
    </section>
  );
}

function Leave() {
  const waiting = useOutbox().filter((q) => !q.discarded).length;
  const logout = useSignOut();
  return (
    <section>
      {waiting > 0 && (
        <p>
          {tr("Tienes {count} por enviar. Si cierras sesión, eso se queda en este dispositivo y solo se envía cuando vuelvas a entrar tú.", { count: pluralize(waiting, "movimiento") })}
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
        {tr("Cerrar sesión")}
      </button>
    </section>
  );
}
