import { FileList } from "../../../shared/ui/blocks/FileList.tsx";
import { errorText } from "../../../shared/lib/errors.ts";
import type { ChatMessage } from "../../../api/types/banker/ChatMessage";
import { useBankerName } from "../../companion/facades/company.ts";
import { sentFiles } from "../model/banker.ts";
import { Proposal } from "./Proposal.tsx";
import { tr } from "../../../shared/language/tr.ts";

const ATTACHED = { photo: tr("Foto"), voice: tr("Nota de voz") };

export function Message({ m, onRetry }: { m: ChatMessage; onRetry: () => void }) {
  const { name } = useBankerName();
  const mine = m.role === "user";
  // A recording is not kept, nor were the photos before: without them here, there is nothing to send again.
  const canRetry = m.attachment === null || sentFiles.has(m.id) || (m.attachment === "voice" ? m.text !== "" : m.files.length > 0);
  return (
    <article className={`message ${m.role}`}>
      <p className="sr-only">{mine ? tr("Tú:") : `${name}:`}</p>
      <FileList files={m.files} />
      {m.attachment && !(m.attachment === "photo" && m.files.length) && <p className="attached">{ATTACHED[m.attachment]}</p>}
      {m.text && <p className="said">{m.text}</p>}
      {m.status === "failed" && (
        <div className="failed" role="alert">
          <p className="error">{m.error ? errorText(m.error) : tr("No se pudo responder.")}</p>
          {canRetry ? (
            <button type="button" className="button" onClick={onRetry}>
              {tr("Reintentar")}
            </button>
          ) : (
            <p className="muted">{tr("Vuelve a enviarla para intentarlo de nuevo.")}</p>
          )}
        </div>
      )}
      {m.proposals.map((p) => (
        <Proposal key={p.id} p={p} />
      ))}
    </article>
  );
}
