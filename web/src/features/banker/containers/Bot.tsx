import { useBot, useCreateCode, useRemoveBot, useUnlinkBot, useSaveBot } from "../facades/bots.ts";
import { problemOf, SERVICE_NAME, TOKEN_HELP, type Service } from "../model/bots.ts";
import { useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { BotStatus } from "../../../api/types/banker/BotStatus";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** The same assistant through the bot of this Keel, which is one for everyone. */
export function Bot({ service, admin }: { service: Service; admin: boolean }) {
  const q = useBot(service);
  const name = SERVICE_NAME[service];
  return (
    <section className="discord" aria-labelledby={`t-${service}`}>
      <h2 id={`t-${service}`}>{name}</h2>
      <p className="muted">
        {tr("Háblale también desde {name}, por mensaje privado con el bot de este Keel. A cada persona le responde sobre lo suyo. Lo que escribas ahí, las fotos y las notas de voz quedan además en {name}.", { name })}
      </p>
      {q.isPending ? <Loading /> : q.isError ? <Failure error={q.error} onRetry={() => void q.refetch()} /> : <Settings s={q.data} service={service} admin={admin} />}
    </section>
  );
}

type Props = { s: BotStatus; service: Service; admin: boolean };

function Settings({ s, service, admin }: Props) {
  const [changing, setChanging] = useState(false);
  const [removing, setRemoving] = useState(false);
  const code = useCreateCode(service);
  const remove = useRemoveBot(service);
  const unlink = useUnlinkBot(service);
  if (s.token === "missing") return admin ? <Token service={service} /> : <p>{tr("Todavía no hay un bot. Lo configura quien administra este Keel.")}</p>;
  const name = SERVICE_NAME[service];
  const problem = problemOf(s, service, admin);
  const broken = problem !== null;
  return (
    <>
      <p role="status">
        {broken ? (
          <span className="error">{problem}</span>
        ) : (
          <>
            {rich(s.connected ? "{name} está conectado." : "{name} se está conectando.", { name: <strong>{s.bot_name}</strong> })}{" "}
            {s.linked ? tr("Te responde a ti, {name}.", { name: s.linked }) : tr("Falta que te reconozca.")}
          </>
        )}
      </p>
      {!broken && s.code && <Steps service={service} code={s.code} invite={s.invite} />}
      {!broken && s.code && <p className="help">{tr("Sirve durante 15 minutos. A quien lo escriba, el bot le responderá sobre tus finanzas: no lo compartas.")}</p>}
      {admin && (broken || changing) && <Token service={service} onDone={() => setChanging(false)} />}
      <div className="steps">
        {!broken && !s.code && (
          <button type="button" className="button" disabled={code.isPending} onClick={() => code.mutate(undefined, { onError: notifyError })}>
            {s.linked ? tr("Vincular otra cuenta") : tr("Vincular mi cuenta")}
          </button>
        )}
        {s.linked && (
          <button
            type="button"
            className="button"
            disabled={unlink.isPending}
            onClick={() => unlink.mutate(undefined, { onSuccess: () => notify(tr("El bot ya no te responde")), onError: notifyError })}
          >
            {tr("Desvincular")}
          </button>
        )}
        {admin && !broken && !changing && (
          <button type="button" className="button" onClick={() => setChanging(true)}>
            {tr("Cambiar el token")}
          </button>
        )}
        {admin && (
          <button type="button" className="button quiet" onClick={() => setRemoving(true)}>
            {tr("Quitar {name}", { name })}
          </button>
        )}
      </div>
      <Sheet title={tr("Quitar {name}", { name })} open={removing} onClose={() => setRemoving(false)}>
        <div className="form">
          <p>{tr("Keel borra el token y el bot deja de responderles a todos. Las conversaciones y los movimientos se quedan.")}</p>
          <footer className="sheet-foot">
            {remove.isError && (
              <p className="error" role="alert">
                {messageOf(remove.error)}
              </p>
            )}
            <button
              type="button"
              className="button strong"
              disabled={remove.isPending}
              onClick={() =>
                void remove.mutateAsync(undefined).then(
                  () => notify(`${name} desconectado`),
                  () => {},
                )
              }
            >
              {tr("Quitar el bot")}
            </button>
          </footer>
        </div>
      </Sheet>
    </>
  );
}

/** What is missing for the bot to know who writes. */
function Steps({ service, code, invite }: { service: Service; code: string; invite: string | null }) {
  const written = <strong className="link-code">{code}</strong>;
  if (service === "telegram")
    return (
      <>
        {invite && (
          <a className="button strong" href={invite} target="_blank" rel="noreferrer">
            {tr("Abrir el bot en Telegram")}
          </a>
        )}
        <p>{rich("Ahí toca «Iniciar». Si ya habías hablado con él, mándale este código: {written}", { written })}</p>
      </>
    );
  return (
    <ol className="link-steps">
      {invite && (
        <li>
          {rich("{link}, para poder escribirle. Si ya comparten uno, sáltate este paso.", { link: <a href={invite} target="_blank" rel="noreferrer">
            {tr("Agrega el bot a un servidor tuyo")}
          </a> })}
        </li>
      )}
      <li>{rich("Mándale este código por mensaje privado: {written}", { written })}</li>
    </ol>
  );
}

function Token({ service, onDone }: { service: Service; onDone?: () => void }) {
  const [token, setToken] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const save = useSaveBot(service);
  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!token.trim()) return;
    void save.mutateAsync({ token: token.trim() }).then(
      // What is above the form already says that it was saved.
      () => onDone?.(),
      // The form shows its own error.
      () => {},
    );
  }
  return (
    <form className="form" onSubmit={onSubmit} noValidate>
      <Field
        label={tr("Token del bot")}
        error={submitted && !token.trim() ? tr("Pega el token.") : undefined}
        help={TOKEN_HELP[service]}
      >
        {(a) => <input {...a} type="password" autoComplete="off" spellCheck={false} maxLength={200} value={token} onChange={(e) => setToken(e.target.value)} />}
      </Field>
      {save.isError && (
        <p className="error" role="alert">
          {messageOf(save.error)}
        </p>
      )}
      <div className="actions">
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? tr("Comprobando…") : tr("Guardar el bot")}
        </button>
      </div>
    </form>
  );
}
