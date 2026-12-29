import { useUnlockAssistant, useDeleteConversation } from "../facades/banker.ts";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { navigate } from "../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { chatPath, usd } from "../model/banker.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function Blocked({ why, status }: { why: "off" | "key" | "limit"; status: AssistantStatus }) {
  const unlock = useUnlockAssistant();
  if (why === "limit") {
    return (
      <div className="notice">
        <p>
          {rich("{strong} llevas {usd} de {usd2}. El resto de Keel sigue igual.", { strong: <strong>{tr("Llegaste al tope del mes:")}</strong>, usd: usd(status.spent), usd2: usd(status.settings!.monthly_limit) })}
        </p>
        <div className="actions">
          <button type="button" className="button strong" disabled={unlock.isPending} onClick={() => unlock.mutate(undefined, { onError: notifyError })}>
            {tr("Seguir usándolo este mes")}
          </button>
          <Link className="button" href="/asistente">
            {tr("Cambiar el tope")}
          </Link>
        </div>
      </div>
    );
  }
  return (
    <div className="empty">
      <p>
        {why === "off"
          ? tr("El Banker registra gastos por ti a partir de un mensaje, una foto o una nota de voz, y responde preguntas sobre tus finanzas. Usa un modelo de un proveedor que eliges tú, con tu propia clave, o uno que corra en tu red.")
          : tr("Falta la clave del proveedor, o se guardó en otra instalación y hay que escribirla de nuevo.")}
      </p>
      <Link className="button strong" href="/asistente">
        {tr("Configurar el Banker")}
      </Link>
    </div>
  );
}

export function Remove({ id, onDone }: { id: string; onDone: () => void }) {
  const remove = useDeleteConversation(id);
  return (
    <div className="form">
      <p>{tr("Se borran los mensajes y las propuestas sin confirmar. Los movimientos que confirmaste se quedan. No se puede deshacer.")}</p>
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
                notify(tr("Conversación eliminada"));
              },
            })
          }
        >
          {tr("Eliminar conversación")}
        </button>
      </footer>
    </div>
  );
}
