import { useUnlockAssistant, useDeleteConversation } from "../facades/banker.ts";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { AssistantStatus } from "../../../api/types/AssistantStatus";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { navigate } from "../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { chatPath, usd } from "../model/banker.ts";

export function Blocked({ why, status }: { why: "off" | "key" | "limit"; status: AssistantStatus }) {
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
          ? "El Banker registra gastos por ti a partir de un mensaje, una foto o una nota de voz, y responde preguntas sobre tus finanzas. Usa un modelo de un proveedor que eliges tú, con tu propia clave, o uno que corra en tu red."
          : "Falta la clave del proveedor, o se guardó en otra instalación y hay que escribirla de nuevo."}
      </p>
      <Link className="button strong" href="/asistente">
        Configurar el Banker
      </Link>
    </div>
  );
}

export function Remove({ id, onDone }: { id: string; onDone: () => void }) {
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
