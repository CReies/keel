import { useUnlockAssistant, useDeleteConversation } from "../facades/banker.ts";
import { FileList } from "../../../shared/ui/blocks/FileList.tsx";
import { useEffect, useRef, useState } from "react";
import { ApiError, messageOf, errorText } from "../../../shared/lib/errors.ts";
import type { AssistantStatus } from "../../../api/types/AssistantStatus";
import type { ChatMessage } from "../../../api/types/ChatMessage";
import type { ConversationSummary } from "../../../api/types/ConversationSummary";
import { useConnection } from "../../transactions/facades/pending.ts";
import { dayOf, shortDate, timeOf, today } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useWide } from "../../../shared/lib/media.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Composer } from "./Composer.tsx";
import { blockOf, chatPath, sentFiles, usd } from "../model/banker.ts";
import { Proposal } from "./Proposal.tsx";
import { isAnswering, useAssistant, useConversation, useConversations, useSend } from "../facades/banker.ts";

export function Banker() {
  const wide = useWide();
  const id = new URLSearchParams(useSearch()).get("c");
  const status = useAssistant();
  const [fresh, setFresh] = useState(newId);
  const { online } = useConnection();
  if (status.isPending) return <Loading title="Banker" />;
  if (status.isError) return <Failure title="Banker" error={status.error} onRetry={() => void status.refetch()} />;
  const s = status.data;
  return (
    <div className="banker">
      {wide && s.settings && (
        <aside aria-label="Conversaciones">
          <Link className="button" href={chatPath()} aria-current={id ? undefined : "page"}>
            Nueva conversación
          </Link>
          <Conversations current={id} />
        </aside>
      )}
      <Chat
        key={id ?? fresh}
        id={id ?? fresh}
        exists={id !== null}
        status={s}
        online={online}
        onStart={() => {
          navigate(chatPath(fresh), { replace: true });
          setFresh(newId());
        }}
      />
    </div>
  );
}

function Chat({ id, exists, status, online, onStart }: { id: string; exists: boolean; status: AssistantStatus; online: boolean; onStart: () => void }) {
  const wide = useWide();
  const q = useConversation(id, exists);
  const send = useSend(id);
  const [removing, setRemoving] = useState(false);
  const messages = q.data?.messages ?? [];
  const busy = isAnswering(q.data);
  const block = blockOf(status);
  const end = useRef<HTMLDivElement>(null);
  const last = messages.at(-1);
  // To the newest one, when something arrives.
  useEffect(() => {
    if (last) end.current?.scrollIntoView({ block: "end" });
  }, [last?.id, last?.status]);

  async function onSend(...message: Parameters<typeof send>) {
    await send(...message);
    if (!exists) onStart();
  }
  const missing = q.error instanceof ApiError && q.error.code === "conversation_not_found";
  return (
    <section className="chat" aria-labelledby="t-chat">
      <header className="head">
        <h1 id="t-chat">{exists ? (q.data?.title ?? "Banker") : "Banker"}</h1>
        {exists && (
          <div className="steps">
            {!wide && (
              <Link className="button quiet" href={chatPath()}>
                Conversaciones
              </Link>
            )}
            {q.data && (
              <button type="button" className="button quiet" onClick={() => setRemoving(true)}>
                Eliminar
              </button>
            )}
          </div>
        )}
      </header>
      {exists && q.isPending ? (
        <Loading />
      ) : missing ? (
        <div className="empty">
          <p>Esa conversación ya no existe.</p>
          <Link className="button" href={chatPath()}>
            Nueva conversación
          </Link>
        </div>
      ) : exists && q.isError && !q.data ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <div className="messages" role="log" aria-label="Mensajes">
          {!exists && status.settings && <Welcome wide={wide} />}
          {messages.map((m) => (
            <Message key={m.id} m={m} onRetry={() => send(m.id, "", sentFiles.get(m.id) ?? { photos: [] }).catch(notifyError)} />
          ))}
          {busy && <p className="thinking">Pensando…</p>}
          <div ref={end} className="chat-end" />
        </div>
      )}
      {!missing && (
        <div className="composer-place">
          {!online ? (
            <p className="muted">El Banker necesita conexión. Mientras tanto puedes usar Registrar.</p>
          ) : block ? (
            <Blocked why={block} status={status} />
          ) : (
            <Composer busy={busy} reads={status.settings!.reads_images} listens={status.listens} onSend={onSend} />
          )}
        </div>
      )}
      <Sheet title="Eliminar conversación" open={removing} onClose={() => setRemoving(false)}>
        <Remove id={id} onDone={() => setRemoving(false)} />
      </Sheet>
    </section>
  );
}

const Welcome = ({ wide }: { wide: boolean }) => (
  <>
    <p className="muted">
      Cuéntale qué compraste, mándale la foto del recibo, si quieres con una nota de voz que la explique, o pregúntale por tus finanzas. Nada se guarda hasta que lo confirmes.
    </p>
    {!wide && <Conversations current={null} />}
  </>
);

function Conversations({ current }: { current: string | null }) {
  const { data } = useConversations();
  if (!data?.length) return null;
  const when = (c: ConversationSummary) => (dayOf(c.updated_at) === today() ? timeOf(c.updated_at) : shortDate(dayOf(c.updated_at)));
  return (
    <nav className="conversations" aria-label="Conversaciones anteriores">
      <ul>
        {data.map((c) => (
          <li key={c.id}>
            <Link href={chatPath(c.id)} aria-current={c.id === current ? "page" : undefined}>
              <span>{c.title}</span>
              <span className="muted"><time dateTime={new Date(c.updated_at * 1000).toISOString()}>{when(c)}</time></span>
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}

const ATTACHED = { photo: "Foto", voice: "Nota de voz" };

function Message({ m, onRetry }: { m: ChatMessage; onRetry: () => void }) {
  const mine = m.role === "user";
  // A recording is not kept, nor were the photos before: without them here, there is nothing to send again.
  const canRetry = m.attachment === null || sentFiles.has(m.id) || (m.attachment === "voice" ? m.text !== "" : m.files.length > 0);
  return (
    <article className={`message ${m.role}`}>
      <p className="sr-only">{mine ? "Tú:" : "Banker:"}</p>
      <FileList files={m.files} />
      {m.attachment && !(m.attachment === "photo" && m.files.length) && <p className="attached">{ATTACHED[m.attachment]}</p>}
      {m.text && <p className="said">{m.text}</p>}
      {m.status === "failed" && (
        <div className="failed" role="alert">
          <p className="error">{m.error ? errorText(m.error) : "No se pudo responder."}</p>
          {canRetry ? (
            <button type="button" className="button" onClick={onRetry}>
              Reintentar
            </button>
          ) : (
            <p className="muted">Vuelve a enviarla para intentarlo de nuevo.</p>
          )}
        </div>
      )}
      {m.proposals.map((p) => (
        <Proposal key={p.id} p={p} />
      ))}
    </article>
  );
}

function Blocked({ why, status }: { why: "off" | "key" | "limit"; status: AssistantStatus }) {
  const unlock = useUnlockAssistant();
  if (why === "limit") {
    return (
      <div className="notice">
        <p>
          <strong>Llegaste al tope del mes:</strong> llevas {usd(status.spent)} de {usd(status.settings!.monthly_limit)}. El resto de Keel sigue igual.
        </p>
        <div className="actions">
          <button type="button" className="button strong" disabled={unlock.isPending} onClick={() => unlock.mutate(undefined, { onError: notifyError })}>
            Seguir usándolo este mes
          </button>
          <Link className="button" href="/asistente">
            Cambiar el tope
          </Link>
        </div>
      </div>
    );
  }
  return (
    <div className="empty">
      <p>
        {why === "off"
          ? "El Banker registra gastos por ti a partir de un mensaje, una foto o una nota de voz, y responde preguntas sobre tus finanzas. Usa un modelo de un proveedor que eliges tú, con tu propia clave."
          : "Falta la clave del proveedor, o se guardó en otra instalación y hay que escribirla de nuevo."}
      </p>
      <Link className="button strong" href="/asistente">
        Configurar el Banker
      </Link>
    </div>
  );
}

function Remove({ id, onDone }: { id: string; onDone: () => void }) {
  const remove = useDeleteConversation(id);
  return (
    <div className="form">
      <p>Se borran los mensajes y las propuestas sin confirmar. Los movimientos que confirmaste se quedan. No se puede deshacer.</p>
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
            remove.mutate(undefined, {
              onSuccess() {
                onDone();
                navigate(chatPath(), { replace: true });
                notify("Conversación eliminada");
              },
            })
          }
        >
          Eliminar conversación
        </button>
      </footer>
    </div>
  );
}
