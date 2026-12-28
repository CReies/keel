import { useBot, useCreateCode, useRemoveBot, useUnlinkBot, useSaveBot } from "../facades/bots.ts";
import { problemOf, SERVICE_NAME, TOKEN_HELP, type Service } from "../model/bots.ts";
import { useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { BotStatus } from "../../../api/types/BotStatus";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";

/** The same assistant through the bot of this Keel, which is one for everyone. */
export function Bot({ service, admin }: { service: Service; admin: boolean }) {
  const q = useBot(service);
  const name = SERVICE_NAME[service];
  return (
    <section className="discord" aria-labelledby={`t-${service}`}>
      <h2 id={`t-${service}`}>{name}</h2>
      <p className="muted">
        Háblale también desde {name}, por mensaje privado con el bot de este Keel. A cada persona le responde sobre lo suyo. Lo que escribas ahí, las fotos y las notas de voz quedan además en {name}.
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
  if (s.token === "missing") return admin ? <Token service={service} /> : <p>Todavía no hay un bot. Lo configura quien administra este Keel.</p>;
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
            <strong>{s.bot_name}</strong> {s.connected ? "está conectado" : "se está conectando"}
            {s.linked ? `. Te responde a ti, ${s.linked}.` : ". Falta que te reconozca."}
          </>
        )}
      </p>
      {!broken && s.code && <Steps service={service} code={s.code} invite={s.invite} />}
      {!broken && s.code && <p className="help">Sirve durante 15 minutos. A quien lo escriba, el bot le responderá sobre tus finanzas: no lo compartas.</p>}
      {admin && (broken || changing) && <Token service={service} onDone={() => setChanging(false)} />}
      <div className="steps">
        {!broken && !s.code && (
          <button type="button" className="button" disabled={code.isPending} onClick={() => code.mutate(undefined, { onError: notifyError })}>
            {s.linked ? "Vincular otra cuenta" : "Vincular mi cuenta"}
          </button>
        )}
        {s.linked && (
          <button
            type="button"
            className="button"
            disabled={unlink.isPending}
            onClick={() => unlink.mutate(undefined, { onSuccess: () => notify("El bot ya no te responde"), onError: notifyError })}
          >
            Desvincular
          </button>
        )}
        {admin && !broken && !changing && (
          <button type="button" className="button" onClick={() => setChanging(true)}>
            Cambiar el token
          </button>
        )}
        {admin && (
          <button type="button" className="button quiet" onClick={() => setRemoving(true)}>
            Quitar {name}
          </button>
        )}
      </div>
      <Sheet title={`Quitar ${name}`} open={removing} onClose={() => setRemoving(false)}>
        <div className="form">
          <p>Keel borra el token y el bot deja de responderles a todos. Las conversaciones y los movimientos se quedan.</p>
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
              Quitar el bot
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
      <p>
        {invite && (
          <a className="button strong" href={invite} target="_blank" rel="noreferrer">
            Abrir el bot en Telegram
          </a>
        )}
        <span className="help">Ahí toca «Iniciar». Si ya habías hablado con él, mándale este código: {written}</span>
      </p>
    );
  return (
    <ol className="link-steps">
      {invite && (
        <li>
          <a href={invite} target="_blank" rel="noreferrer">
            Agrega el bot a un servidor tuyo
          </a>
          , para poder escribirle. Si ya comparten uno, sáltate este paso.
        </li>
      )}
      <li>Mándale este código por mensaje privado: {written}</li>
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
        label="Token del bot"
        error={submitted && !token.trim() ? "Pega el token." : undefined}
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
          {save.isPending ? "Comprobando…" : "Guardar el bot"}
        </button>
      </div>
    </form>
  );
}
