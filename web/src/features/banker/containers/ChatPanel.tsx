import { useEffect, useEffectEvent, useRef, useState } from "react";
import { tr } from "../../../shared/language/tr.ts";
import { newId } from "../../../shared/lib/id.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { setTalking, useBankerName } from "../../companion/facades/company.ts";
import { useAssistant } from "../facades/banker.ts";
import { chatPath } from "../model/banker.ts";
import { Chat } from "./Chat.tsx";
import "./chat-panel.css";

/** A new conversation each time it is opened. The page behind can still be used. */
export default function ChatPanel({ onClose }: { onClose: () => void }) {
  const [id] = useState(newId);
  const [exists, setExists] = useState(false);
  const { name } = useBankerName();
  const status = useAssistant();
  const panel = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    setTalking(true);
    return () => setTalking(false);
  }, []);
  // To write at once. If there is nowhere to write, to the panel, so that it is read.
  useEffect(() => {
    if (!status.isPending) (panel.current?.querySelector("textarea") ?? panel.current)?.focus();
  }, [status.isPending]);
  const onEscape = useEffectEvent((e: KeyboardEvent) => {
    if (e.key === "Escape" && !e.defaultPrevented) onClose();
  });
  useEffect(() => {
    const element = panel.current!;
    const listen = (e: KeyboardEvent) => onEscape(e);
    element.addEventListener("keydown", listen);
    return () => element.removeEventListener("keydown", listen);
  }, []);
  return (
    <dialog ref={panel} open className="chat-panel" aria-labelledby="t-chat-panel" tabIndex={-1}>
      <header>
        <h2 id="t-chat-panel">{name}</h2>
        <Link className="button quiet" href={chatPath(exists ? id : undefined)}>
          {tr("Ver completo")}
        </Link>
        <button type="button" className="button quiet" onClick={onClose}>
          {tr("Cerrar")}
        </button>
      </header>
      {status.isPending && <Loading />}
      {status.isError && <Failure error={status.error} onRetry={() => void status.refetch()} />}
      {status.isSuccess && <Chat bare id={id} exists={exists} status={status.data} onStart={() => setExists(true)} />}
    </dialog>
  );
}
