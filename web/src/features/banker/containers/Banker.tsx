import { titleOf } from "../model/titles.ts";
import { useEffect, useRef, useState } from "react";
import { ApiError } from "../../../shared/lib/errors.ts";
import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { ChatMessage } from "../../../api/types/banker/ChatMessage";
import type { ConversationSummary } from "../../../api/types/banker/ConversationSummary";
import { useConnection } from "../../transactions/facades/pending.ts";
import { dayOf, shortDate, timeOf, today } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useWide } from "../../../shared/lib/device/media.ts";
import { notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Composer } from "./Composer.tsx";
import { blockOf, chatPath, sentFiles } from "../model/banker.ts";
import { isAnswering, useAssistant, useConversation, useConversations, useSend } from "../facades/banker.ts";
import { setMood, useBankerName } from "../../companion/facades/company.ts";
import { Blocked, Remove } from "./ChatActions.tsx";
import { Message } from "./Message.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function Banker() {
  const wide = useWide();
  const id = new URLSearchParams(useSearch()).get("c");
  const status = useAssistant();
  const [fresh, setFresh] = useState(newId);
  const { online } = useConnection();
  const { name } = useBankerName();
  if (status.isPending) return <Loading title={name} />;
  if (status.isError) return <Failure title={name} error={status.error} onRetry={() => void status.refetch()} />;
  const s = status.data;
  return (
    <div className="banker">
      {wide && s.settings && (
        <aside aria-label={tr("Conversaciones")}>
          <Link className="button" href={chatPath()} aria-current={id ? undefined : "page"}>
            {tr("Nueva conversación")}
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
  const banker = useBankerName();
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

  useMoodOf(q.data?.messages, busy);

  async function onSend(...message: Parameters<typeof send>) {
    await send(...message);
    if (!exists) onStart();
  }
  const missing = q.error instanceof ApiError && q.error.code === "conversation_not_found";
  return (
    <section className="chat" aria-labelledby="t-chat">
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
      {exists && q.isPending ? (
        <Loading />
      ) : missing ? (
        <div className="empty">
          <p>{tr("Esa conversación ya no existe.")}</p>
          <Link className="button" href={chatPath()}>
            {tr("Nueva conversación")}
          </Link>
        </div>
      ) : exists && q.isError && !q.data ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <div className="messages" role="log" aria-label={tr("Mensajes")}>
          {!exists && status.settings && <Welcome wide={wide} />}
          {messages.map((m) => (
            <Message key={m.id} m={m} onRetry={() => send(m.id, "", sentFiles.get(m.id) ?? { photos: [] }).catch(notifyError)} />
          ))}
          {busy && <p className="thinking">{tr("Pensando…")}</p>}
          <div ref={end} className="chat-end" />
        </div>
      )}
      {!missing && (
        <div className="composer-place">
          {!online ? (
            <p className="muted">{tr("{the} necesita conexión. Mientras tanto puedes usar Registrar.", { the: banker.the })}</p>
          ) : block ? (
            <Blocked why={block} status={status} />
          ) : (
            <Composer busy={busy} reads={status.settings!.reads_images} listens={status.listens} onSend={onSend} />
          )}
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

const Welcome = ({ wide }: { wide: boolean }) => (
  <>
    <p className="muted">
      {tr("Cuéntale qué compraste, mándale la foto del recibo, si quieres con una nota de voz que la explique, o pregúntale por tus finanzas. Nada se guarda hasta que lo confirmes.")}
    </p>
    {!wide && <Conversations current={null} />}
  </>
);

function Conversations({ current }: { current: string | null }) {
  const { data } = useConversations();
  if (!data?.length) return null;
  const when = (c: ConversationSummary) => (dayOf(c.updated_at) === today() ? timeOf(c.updated_at) : shortDate(dayOf(c.updated_at)));
  return (
    <nav className="conversations" aria-label={tr("Conversaciones anteriores")}>
      <ul>
        {data.map((c) => (
          <li key={c.id}>
            <Link href={chatPath(c.id)} aria-current={c.id === current ? "page" : undefined}>
              <span>{titleOf(c.title)}</span>
              <span className="muted"><time dateTime={new Date(c.updated_at * 1000).toISOString()}>{when(c)}</time></span>
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}
