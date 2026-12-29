import { useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { useUsers, useInviteUser, useRenewCode, useChangeUser } from "../facades/users.ts";
import type { Invitation } from "../../../api/types/session/Invitation";
import type { User } from "../../../api/types/session/User";
import { dayOf, shortDate } from "../../../shared/lib/dates.ts";
import { done, tick } from "../../../shared/lib/device/haptics.ts";
import { ADD_USER, COPY, Icon, NEXT, SHARE, USER } from "../../../shared/ui/elements/Icon.tsx";
import { newId } from "../../../shared/lib/id.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

const stateOf = (u: User) => (u.admin ? tr("Administra este Keel") : !u.active ? tr("Desactivado, no puede entrar") : u.invited ? tr("Falta que use su código") : tr("Con acceso"));

/** Only the administrator gets here. */
export default function Users() {
  const q = useUsers();
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState<{ key: string; user?: User }>({ key: "" });
  const openSheet = (user?: User) => {
    setCurrent({ key: newId(), ...(user && { user }) });
    setOpen(true);
  };
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const close = () => setOpen(false);
  return (
    <section>
      <p className="muted">{tr("Cada persona tiene su propio Keel: sus cuentas, su Banker y su clave. Aquí no ves nada de eso, aunque quien administra el servidor sí puede leer sus archivos.")}</p>
      <button type="button" className="button strong" onClick={() => openSheet()}>
        <Icon d={ADD_USER} size={20} />
        {tr("Invitar a alguien")}
      </button>
      <ul className="item-list">
        {q.data.map((u) => {
          const text = (
            <>
              <Icon d={USER} />
              <span className="item-text">
                <span className="item-name">{u.name}</span>
                <span className="status muted">{stateOf(u)}</span>
              </span>
            </>
          );
          return (
            <li key={u.id}>
              {u.admin ? (
                <div className="item">{text}</div>
              ) : (
                <button type="button" className={u.active ? "item" : "item off"} onClick={() => openSheet(u)}>
                  {text}
                  <Icon d={NEXT} size={18} />
                </button>
              )}
            </li>
          );
        })}
      </ul>
      <Sheet title={current.user?.name ?? tr("Invitar a alguien")} open={open} onClose={close}>
        {current.user ? <Person key={current.key} user={current.user} onDone={close} /> : <Invite key={current.key} onDone={close} />}
      </Sheet>
    </section>
  );
}

function Invite({ onDone }: { onDone: () => void }) {
  const [name, setName] = useState("");
  const invite = useInviteUser();
  if (invite.data) return <Code invitation={invite.data} onDone={onDone} />;
  function onSubmit(e: FormEvent) {
    e.preventDefault();
    invite.mutate({ name }, { onSuccess: done });
  }
  return (
    <form className="form" onSubmit={onSubmit}>
      <Field label={tr("Usuario")} error={invite.isError ? messageOf(invite.error) : undefined} help={tr("Con ese nombre va a entrar. Después lo puede cambiar.")}>
        {(a) => <input {...a} required maxLength={40} value={name} autoComplete="off" autoCapitalize="none" spellCheck={false} onChange={(e) => setName(e.target.value)} />}
      </Field>
      <p className="muted">{tr("Keel te da un código para que se lo pases. Con él crea su contraseña, que tú no ves.")}</p>
      <footer className="sheet-foot">
        <button className="button strong" disabled={invite.isPending}>
          {invite.isPending ? tr("Creando…") : tr("Crear el código")}
        </button>
      </footer>
    </form>
  );
}

function Person({ user, onDone }: { user: User; onDone: () => void }) {
  const renew = useRenewCode(user.id);
  const change = useChangeUser(user.id);
  if (renew.data) return <Code invitation={renew.data} onDone={onDone} />;
  const busy = renew.isPending || change.isPending;
  return (
    <div className="form person">
      <p className="muted">{stateOf(user)}</p>
      {user.active && (
        <section>
          <h3>{tr("Dar un código nuevo")}</h3>
          <p className="muted">
            {user.invited ? tr("El código anterior deja de servir.") : tr("Si olvidó su contraseña. La actual deja de servir y se cierran sus sesiones; sus finanzas quedan igual.")}
          </p>
          <button type="button" className="button" disabled={busy} onClick={() => renew.mutate(undefined, { onSuccess: done, onError: notifyError })}>
            {tr("Dar un código nuevo")}
          </button>
        </section>
      )}
      <section>
        <h3>{user.active ? tr("Desactivar") : tr("Reactivar")}</h3>
        <p className="muted">{user.active ? tr("No podrá entrar y se cierran sus sesiones. Sus finanzas se quedan guardadas por si vuelve.") : tr("Vuelve a entrar con su usuario y encuentra todo como lo dejó.")}</p>
        <button
          type="button"
          className={user.active ? "button danger outlined" : "button"}
          disabled={busy}
          onClick={() =>
            change.mutate(
              { active: !user.active },
              {
                onSuccess() {
                  done();
                  onDone();
                  notify(user.active ? tr("{name} ya no puede entrar", { name: user.name }) : tr("{name} puede entrar de nuevo", { name: user.name }));
                },
                onError: notifyError,
              },
            )
          }
        >
          {user.active ? tr("Desactivar") : tr("Reactivar")}
        </button>
      </section>
    </div>
  );
}

/** The only time the code is seen. */
function Code({ invitation: { user, code, expires_at }, onDone }: { invitation: Invitation; onDone: () => void }) {
  const until = shortDate(dayOf(expires_at));
  const message = tr("Entra a Keel en {origin}, toca «Tengo un código» y escribe {code}. Tu usuario es «{name}». El código sirve una vez, hasta el {until}.", { origin: location.origin, code, name: user.name, until });
  const copy = () => {
    tick();
    void navigator.clipboard.writeText(message).then(() => notify(tr("Invitación copiada")), notifyError);
  };
  const share = () => {
    tick();
    // Closing the menu of the phone is not a failure.
    void navigator.share({ text: message }).catch(() => {});
  };
  return (
    <div className="form">
      <p>
        {rich("Pásale este código a {strong}. No se vuelve a mostrar.", { strong: <strong>{user.name}</strong> })}
      </p>
      <p className="invitation-code" role="status" aria-label={tr("Código: {code}", { code })}>
        <span>{code.slice(0, 5)}</span>
        <span>{code.slice(5)}</span>
      </p>
      <p className="muted">
        {tr("En {host} toca «Tengo un código» y crea su contraseña. Sirve una vez, hasta el {until}.", { host: location.host, until })}
      </p>
      {/* Both need HTTPS. Without it the code is copied by hand. */}
      {isSecureContext && (
        <div className="actions">
          {"share" in navigator && (
            <button type="button" className="button" onClick={share}>
              <Icon d={SHARE} size={20} />
              {tr("Compartir")}
            </button>
          )}
          <button type="button" className="button" onClick={copy}>
            <Icon d={COPY} size={20} />
            {tr("Copiar la invitación")}
          </button>
        </div>
      )}
      <footer className="sheet-foot">
        <button type="button" className="button strong" onClick={onDone}>
          {tr("Listo")}
        </button>
      </footer>
    </div>
  );
}
