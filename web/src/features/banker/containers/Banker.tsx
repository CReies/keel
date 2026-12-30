import { titleOf } from "../model/titles.ts";
import { useState } from "react";
import type { ConversationSummary } from "../../../api/types/banker/ConversationSummary";
import { dayOf, shortDate, timeOf, today } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { useWide } from "../../../shared/lib/device/media.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { chatPath } from "../model/banker.ts";
import { useAssistant, useConversations } from "../facades/banker.ts";
import { useBankerName } from "../../companion/facades/company.ts";
import { Chat } from "./Chat.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function Banker() {
  const wide = useWide();
  const id = new URLSearchParams(useSearch()).get("c");
  const status = useAssistant();
  const [fresh, setFresh] = useState(newId);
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
        onStart={() => {
          navigate(chatPath(fresh), { replace: true });
          setFresh(newId());
        }}
      >
        {!wide && <Conversations current={null} />}
      </Chat>
    </div>
  );
}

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
