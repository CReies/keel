import { useState } from "react";
import type { CardStatus } from "../../../api/types/CardStatus";
import type { CardSummary } from "../../../api/types/CardSummary";
import type { CardView } from "../../../api/types/CardView";
import { useSearch } from "../../../shared/lib/route.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { useCard } from "../facades/cards.ts";
import { missingText } from "../model/cards.ts";
import { LimitBar, LimitFoot } from "../ui/Limit.tsx";
import { Progress } from "./Progress.tsx";
import { SettingsSheet } from "./SettingsSheet.tsx";

export function CardPage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useCard(id);
  if (q.isPending) return <Loading title="Tarjeta" />;
  if (q.isError) return <Failure title="Tarjeta" error={q.error} onRetry={() => void q.refetch()} />;
  return <Page key={id} view={q.data} />;
}

function Page({ view: { summary, settings, detail } }: { view: CardView }) {
  const [configuring, setConfiguring] = useState(false);
  const { account_id: id, currency, status } = summary;
  return (
    <>
      <Link className="back" href="/tarjetas">
        Tarjetas
      </Link>
      <header className="head">
        <h1>
          {summary.name}
          {status?.last4 && <span className="muted"> {status.last4}</span>}
        </h1>
        <div className="steps">
          <Link className="button quiet" href={transactionsPath({ account_id: id })}>
            Movimientos
          </Link>
          <Link className="button quiet" href={`/cuenta?id=${id}`}>
            Cuadrar
          </Link>
          {settings && (
            <button type="button" className="button quiet" onClick={() => setConfiguring(true)}>
              Configurar
            </button>
          )}
        </div>
      </header>
      {settings && status && detail ? (
        <>
          <Limit summary={summary} status={status} onAddRate={() => setConfiguring(true)} />
          <Progress summary={summary} detail={detail} />
        </>
      ) : (
        <NotConfigured summary={summary} onConfigure={() => setConfiguring(true)} />
      )}
      <SettingsSheet id={id} currency={currency} settings={settings} open={configuring} onClose={() => setConfiguring(false)} />
    </>
  );
}

const Limit = ({ summary, status, onAddRate }: { summary: CardSummary; status: CardStatus; onAddRate: () => void }) => (
  <>
    <p className="muted">Cupo disponible</p>
    <BigFigure className="grand-total" value={status.available} currency={summary.currency} />
    <LimitBar cards={[summary]} />
    <LimitFoot limit={status.credit_limit} available={status.available} currency={summary.currency} />
    {status.missing_rates.length > 0 && (
      <div className="hint" role="note">
        <p>{missingText(status.missing_rates)}</p>
        <button type="button" className="button" onClick={onAddRate}>
          Agregar la tasa
        </button>
      </div>
    )}
  </>
);

const NotConfigured = ({ summary, onConfigure }: { summary: CardSummary; onConfigure: () => void }) => (
  <div className="empty">
    <p>
      Debes <Amount value={summary.debt} currency={summary.currency} />. Escribe el cupo, el corte y el pago para calcular cada mínimo, o importa un extracto de la tarjeta.
    </p>
    <div className="actions">
      <button type="button" className="button strong" onClick={onConfigure}>
        Configurar tarjeta
      </button>
      <Link className="button" href="/importar">
        Importar
      </Link>
    </div>
  </div>
);
