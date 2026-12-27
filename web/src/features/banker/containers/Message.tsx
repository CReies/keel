import { FileList } from "../../../shared/ui/blocks/FileList.tsx";
import { errorText } from "../../../shared/lib/errors.ts";
import type { ChatMessage } from "../../../api/types/ChatMessage";
import { useBankerName } from "../../companion/facades/company.ts";
import { sentFiles } from "../model/banker.ts";
import { Proposal } from "./Proposal.tsx";

const ATTACHED = { photo: "Foto", voice: "Nota de voz" };

export function Message({ m, onRetry }: { m: ChatMessage; onRetry: () => void }) {
  const { name } = useBankerName();
  const mine = m.role === "user";
  // A recording is not kept, nor were the photos before: without them here, there is nothing to send again.
  const canRetry = m.attachment === null || sentFiles.has(m.id) || (m.attachment === "voice" ? m.text !== "" : m.files.length > 0);
  return (
    <article className={`message ${m.role}`}>
      <p className="sr-only">{mine ? "Tú:" : `${name}:`}</p>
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
