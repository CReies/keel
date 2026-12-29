import { useSession } from "../../session/facades/session.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { CompanySettings } from "../../companion/containers/Company.tsx";
import { SERVICES } from "../model/bots.ts";
import { Bot } from "./Bot.tsx";
import { chatPath, usd } from "../model/banker.ts";
import { staysHome } from "../model/setup.ts";
import { useAssistant } from "../facades/banker.ts";
import { Form } from "./AssistantForm.tsx";
import { tr } from "../../../shared/language/tr.ts";

export default function BankerSettings() {
  const q = useAssistant();
  const admin = useSession().data?.user?.admin;
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return (
    <>
      {q.data.settings ? (
        <section>
          <p className="muted">
            {staysHome(q.data)
              ? tr("Usas un modelo de tu red: no tiene costo y nada de lo que le escribas sale de ahí.")
              : tr("Este mes: {usd} de {usd2}. Es un cálculo de Keel; el cobro real lo ves en tu proveedor.", { usd: usd(q.data.spent), usd2: usd(q.data.settings.monthly_limit) })}
          </p>
          {q.data.ready && (
            <Link className="button" href={chatPath()}>
              {tr("Abrir el chat")}
            </Link>
          )}
        </section>
      ) : (
        <p className="muted">{tr("El asistente que registra lo que le cuentas y responde sobre tus finanzas. Funciona con tu propia clave o con un modelo de tu red.")}</p>
      )}
      <CompanySettings />
      <Form s={q.data} admin={admin ?? false} />
      {/* The bots are of everyone: the administrator sets them up even without using them. */}
      {(q.data.settings || admin) && SERVICES.map((s) => <Bot key={s} service={s} admin={admin ?? false} />)}
    </>
  );
}
