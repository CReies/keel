import { useQuery } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { DiscordInput } from "../api/types/DiscordInput";
import type { DiscordStatus } from "../api/types/DiscordStatus";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";

/** The same assistant through the bot of this Keel, which is one for everyone. */
export function Discord({ admin }: { admin: boolean }) {
  const q = useQuery({
    queryKey: ["discord"],
    queryFn: () => request<DiscordStatus>("GET", "/discord"),
    // What happens in Discord is seen here without reloading.
    refetchInterval: (x) => (x.state.data && x.state.data.token !== "missing" ? 4000 : false),
  });
  return (
    <section className="discord" aria-labelledby="t-discord">
      <h2 id="t-discord">Discord</h2>
      <p className="muted">
        Háblale también desde Discord, por mensaje privado con el bot de este Keel. A cada persona le responde sobre lo suyo. Lo que escribas ahí, las fotos y las notas de voz quedan además en Discord.
      </p>
      {q.isPending ? <Loading /> : q.isError ? <Failure error={q.error} onRetry={() => void q.refetch()} /> : <Bot s={q.data} admin={admin} />}
    </section>
  );
}

function Bot({ s, admin }: { s: DiscordStatus; admin: boolean }) {
  const [changing, setChanging] = useState(false);
  const [removing, setRemoving] = useState(false);
  const code = useWrite(() => request<DiscordStatus>("POST", "/discord/code"));
  const remove = useWrite(() => request<DiscordStatus>("DELETE", "/discord"));
  const unlink = useWrite(() => request<DiscordStatus>("DELETE", "/discord/link"));
  if (s.token === "missing") return admin ? <Token /> : <p>Todavía no hay un bot. Lo configura quien administra este Keel.</p>;
  const broken = s.token === "unreadable" || s.rejected;
  return (
    <>
      <p role="status">
        {broken ? (
          <span className="error">
            {!admin
              ? "El bot no está funcionando. Avísale a quien administra este Keel."
              : s.rejected
                ? "Discord ya no acepta el token. Escribe uno nuevo."
                : "El token se guardó en otra instalación: escríbelo de nuevo."}
          </span>
        ) : (
          <>
            <strong>{s.bot_name}</strong> {s.connected ? "está conectado" : "se está conectando"}
            {s.linked ? `. Te responde a ti, ${s.linked}.` : ". Falta que te reconozca."}
          </>
        )}
      </p>
      {!broken && s.code && (
        <ol className="link-steps">
          {s.invite && (
            <li>
              <a href={s.invite} target="_blank" rel="noreferrer">
                Agrega el bot a un servidor tuyo
              </a>
              , para poder escribirle. Si ya comparten uno, sáltate este paso.
            </li>
          )}
          <li>
            Mándale este código por mensaje privado: <strong className="link-code">{s.code}</strong>
          </li>
        </ol>
      )}
      {!broken && s.code && <p className="help">Sirve durante 15 minutos. A quien lo escriba, el bot le responderá sobre tus finanzas: no lo compartas.</p>}
      {admin && (broken || changing) && <Token onDone={() => setChanging(false)} />}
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
            Quitar Discord
          </button>
        )}
      </div>
      <Sheet title="Quitar Discord" open={removing} onClose={() => setRemoving(false)}>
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
                  () => notify("Discord desconectado"),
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

function Token({ onDone }: { onDone?: () => void }) {
  const [token, setToken] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: DiscordInput) => request<DiscordStatus>("PUT", "/discord", d));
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
        help="Lo da Discord al crear el bot, en su página para desarrolladores. Se guarda cifrado y no se vuelve a mostrar."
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
