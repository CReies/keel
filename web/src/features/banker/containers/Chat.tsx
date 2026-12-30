import { useEffect, useRef, useState, type ReactNode } from "react";
import { ApiError } from "../../../shared/lib/errors.ts";
import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { ChatMessage } from "../../../api/types/banker/ChatMessage";
import { useConnection } from "../../transactions/facades/pending.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useWide } from "../../../shared/lib/device/media.ts";
import { notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Composer } from "./Composer.tsx";
import { blockOf, chatPath, sentFiles } from "../model/banker.ts";
import { isAnswering, useConversation, useSend } from "../facades/banker.ts";
import { setMood, useBankerName } from "../../companion/facades/company.ts";
import { Blocked, Remove } from "./ChatActions.tsx";
import { Message } from "./Message.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = {
  id: string;
  exists: boolean;
  status: AssistantStatus;
  /** Once the first message of a new one is sent. */
  onStart: () => void;
  /** Without its own title: whoever has it around already says it. */
  bare?: boolean;
  /** Before the first message. */
  children?: ReactNode;
};

/** What was said, and where one writes. */
export function Chat({ id, exists, status, onStart, bare = false, children }: Props) {
  const wide = useWide();
  const { online } = useConnection();
  const banker = useBankerName();
  const q = useConversation(id, exists);
  const send = useSend(id);
  const [removing, setRemoving] = useState(false);
  const messages = q.data?.messages ?? [];
  const busy = isAnswering(q.data);
  const block = blockOf(status);
  const end = useRef<HTMLDivElement>(null);
  const { id: lastId, status: lastStatus } = messages.at(-1) ?? {};
  // To the newest one, when something arrives.
  useEffect(() => {
    if (lastId) end.current?.scrollIntoView({ block: "end" });
  }, [lastId, lastStatus]);

  useMoodOf(q.data?.messages, busy);

  async function onSend(...message: Parameters<typeof send>) {
    await send(...message);
    if (!exists) onStart();
  }
  const missing = q.error instanceof ApiError && q.error.code === "conversation_not_found";
  function body() {
    if (exists && q.isPending) return <Loading />;
    if (missing)
      return (
        <div className="empty">
          <p>{tr("Esa conversación ya no existe.")}</p>
          <Link className="button" href={chatPath()}>
            {tr("Nueva conversación")}
          </Link>
        </div>
      );
    if (exists && q.isError && !q.data) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
    return (
      <div className="messages" role="log" aria-label={tr("Mensajes")}>
        {!exists && status.settings && (
          <>
            <p className="muted">
              {tr("Cuéntale qué compraste, mándale la foto del recibo, si quieres con una nota de voz que la explique, o pregúntale por tus finanzas. Nada se guarda hasta que lo confirmes.")}
            </p>
            {children}
          </>
        )}
        {messages.map((m) => (
          <Message key={m.id} m={m} onRetry={() => send(m.id, "", sentFiles.get(m.id) ?? { photos: [] }).catch(notifyError)} />
        ))}
        {busy && <p className="thinking">{tr("Pensando…")}</p>}
        <div ref={end} className="chat-end" />
      </div>
    );
  }
  return (
    <section className="chat" {...(bare ? { "aria-label": banker.name } : { "aria-labelledby": "t-chat" })}>
      {!bare && (
        <header className="head">
          <h1 id="t-chat">{exists ? (q.data?.title ?? banker.name) : banker.name}</h1>
          {exists && (
            <div className="steps">
              {!wide && (
                <Link className="button quiet" href={chatPath()}>
                  {tr("Conversaciones")}
                </Link>
              )}
              {q.data && (
                <button type="button" className="button quiet" onClick={() => setRemoving(true)}>
                  {tr("Eliminar")}
                </button>
              )}
            </div>
          )}
        </header>
      )}
      {body()}
      {!missing && (
        <div className="composer-place">
          {!online && <p className="muted">{tr("{the} necesita conexión. Mientras tanto puedes usar Registrar.", { the: banker.the })}</p>}
          {online && block && <Blocked why={block} status={status} />}
          {online && !block && <Composer busy={busy} reads={status.settings!.reads_images} listens={status.listens} onSend={onSend} />}
        </div>
      )}
      <Sheet title={tr("Eliminar conversación")} open={removing} onClose={() => setRemoving(false)}>
        <Remove id={id} onDone={() => setRemoving(false)} />
      </Sheet>
    </section>
  );
}

/** Tells what is going on to whoever keeps the Banker company. */
function useMoodOf(messages: ChatMessage[] | undefined, busy: boolean) {
  const isRead = messages !== undefined;
  const proposals = (messages ?? []).flatMap((m) => m.proposals);
  const confirmed = proposals.filter((p) => p.status === "confirmed").length;
  // What was already confirmed on opening it is not news.
  const before = useRef<number>(undefined);
  const asks = messages?.at(-1)?.proposals.some((p) => p.status === "open") ?? false;
  useEffect(() => {
    if (!isRead) return;
    const happy = before.current !== undefined && confirmed === before.current + 1;
    before.current = confirmed;
    if (busy) setMood("thinking");
    else if (asks) setMood("asking");
    else setMood(happy ? "happy" : "calm");
  }, [isRead, busy, asks, confirmed]);
  useEffect(() => () => setMood("calm"), []);
}
