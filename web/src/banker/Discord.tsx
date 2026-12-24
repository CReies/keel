import { useQuery } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { messageOf, request } from "../api/client.ts";
import { useWrite } from "../api/queries.ts";
import type { DiscordInput } from "../api/types/DiscordInput";
import type { DiscordStatus } from "../api/types/DiscordStatus";
import { notify, notifyError } from "../shared/toasts.tsx";
import { Sheet } from "../shared/Sheet.tsx";
import { Failure, Field, Loading } from "../shared/ui.tsx";

/** The same assistant through a bot of one's own. */
export function Discord() {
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
        Háblale también desde Discord, por mensaje privado con un bot tuyo. Lo que escribas ahí, las fotos y las notas de voz quedan además en Discord.
      </p>
      {q.isPending ? <Loading /> : q.isError ? <Failure error={q.error} onRetry={() => void q.refetch()} /> : <Bot s={q.data} />}
    </section>
  );
}

function Bot({ s }: { s: DiscordStatus }) {
  const [changing, setChanging] = useState(false);
  const [removing, setRemoving] = useState(false);
  const code = useWrite(() => request<DiscordStatus>("POST", "/discord/code"));
  const remove = useWrite(() => request<DiscordStatus>("DELETE", "/discord"));
  if (s.token === "missing") return <Token />;
  const broken = s.token === "unreadable" || s.rejected;
  return (
    <>
      <p role="status">
        {broken ? (
          <span className="error">{s.rejected ? "Discord ya no acepta el token. Escribe uno nuevo." : "El token se guardó en otra instalación: escríbelo de nuevo."}</span>
        ) : (
          <>
            <strong>{s.bot_name}</strong> {s.connected ? "está conectado" : "se está conectando"}
            {s.linked ? ` y solo le responde a ${s.linked}.` : ". Falta que te reconozca."}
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
              , para poder escribirle.
            </li>
          )}
          <li>
            Mándale este código por mensaje privado: <strong className="link-code">{s.code}</strong>
          </li>
        </ol>
      )}
      {!broken && s.code && <p className="help">Sirve durante 15 minutos. El bot le responderá solo a quien lo escriba.</p>}
      {(broken || changing) && <Token onDone={() => setChanging(false)} />}
      <div className="steps">
        {!broken && !s.code && (
          <button type="button" className="button" disabled={code.isPending} onClick={() => code.mutate(undefined, { onError: notifyError })}>
            {s.linked ? "Vincular otra cuenta" : "Pedir otro código"}
          </button>
        )}
        {!broken && !changing && (
          <button type="button" className="button" onClick={() => setChanging(true)}>
            Cambiar el token
          </button>
        )}
        <button type="button" className="button quiet" onClick={() => setRemoving(true)}>
          Quitar Discord
        </button>
      </div>
      <Sheet title="Quitar Discord" open={removing} onClose={() => setRemoving(false)}>
        <div className="form">
          <p>Keel borra el token y el bot deja de responder. Tus conversaciones y movimientos se quedan.</p>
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
