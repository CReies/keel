import { useSession } from "../../session/facades/session.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { CompanySettings } from "../../companion/containers/Company.tsx";
import { Discord } from "./Discord.tsx";
import { chatPath, usd } from "../model/banker.ts";
import { useAssistant } from "../facades/banker.ts";
import { Form } from "./AssistantForm.tsx";

export function BankerSettings() {
  const q = useAssistant();
  const admin = useSession().data?.user?.admin;
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return (
    <>
      {q.data.settings ? (
        <section>
          <p className="muted">
            Este mes: {usd(q.data.spent)} de {usd(q.data.settings.monthly_limit)}. Es un cálculo de Keel; el cobro real lo ves en tu proveedor.
          </p>
          {q.data.ready && (
            <Link className="button" href={chatPath()}>
              Abrir el chat
            </Link>
          )}
        </section>
      ) : (
        <p className="muted">El asistente que registra lo que le cuentas y responde sobre tus finanzas. Funciona con tu propia clave, y solo tú la usas.</p>
      )}
      <CompanySettings />
      <Form s={q.data} />
      {/* The bot is of everyone: the administrator sets it up even without using it. */}
      {(q.data.settings || admin) && <Discord admin={admin ?? false} />}
    </>
  );
}
