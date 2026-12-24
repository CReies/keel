import { useState } from "react";
import { request } from "../api/client.ts";
import { useInvestments, useWrite } from "../api/queries.ts";
import type { CdtView } from "../api/types/CdtView";
import type { InvestmentAccount } from "../api/types/InvestmentAccount";
import type { ReceivedInterest } from "../api/types/ReceivedInterest";
import { shortDate, today } from "../shared/dates.ts";
import { Link, navigate, useSearch } from "../shared/route.tsx";
import { notify, notifyError } from "../shared/toasts.tsx";
import { Amount, BigFigure, Failure, Loading } from "../shared/ui.tsx";
import { relativeDay } from "../schedules/model.ts";
import { CdtSheet, ReceiptSheet } from "./CdtSheets.tsx";
import { PAYOUT_NAME, cdtPath, formatDecimal, investmentPath } from "./model.ts";

export function CdtPage() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useInvestments();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const account = q.data.accounts.find((a) => a.cdts.some((c) => c.id === id));
  const cdt = account?.cdts.find((c) => c.id === id);
  if (!account || !cdt) {
    return (
      <div className="empty">
        <p>Ese CDT no existe.</p>
        <Link className="button" href="/inversiones">
          Ver inversiones
        </Link>
      </div>
    );
  }
  return <Page key={cdt.id} cdt={cdt} account={account} />;
}

function Page({ cdt, account }: { cdt: CdtView; account: InvestmentAccount }) {
  const [sheet, setSheet] = useState<"edit" | "renew" | "close" | null>(null);
  const [payment, setPayment] = useState<{ date: string; amount: number }>();
  const [paying, setPaying] = useState(false);
  const reopen = useWrite(() => request<CdtView>("DELETE", `/cdts/${cdt.id}/closing`));
  const remove = useWrite(() => request<null>("DELETE", `/cdts/${cdt.id}?version=${cdt.version}`));
  const close = () => setSheet(null);
  const { terms: t, closing } = cdt;
  const { currency } = account;
  const matured = cdt.status === "matured";
  const waiting = cdt.pending.length > 0;
  return (
    <>
      <Link className="back" href={investmentPath(account.id)}>
        {account.name}
      </Link>
      <header className="head">
        <h1>{cdt.name}</h1>
        {!closing && (
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            Editar
          </button>
        )}
      </header>
      {closing ? (
        <>
          <BigFigure className="grand-total" value={closing.amount} currency={currency} />
          <p>
            Recibido el {shortDate(closing.date)}. Ganaste <Amount value={cdt.earned.net} currency={currency} />.
          </p>
          {closing.renewed_into && (
            <p>
              <Link href={cdtPath(closing.renewed_into)}>Se renovó en otro CDT</Link>
            </p>
          )}
        </>
      ) : (
        <>
          <BigFigure className="grand-total" value={cdt.value} currency={currency} />
          <p>
            Vale hoy, ya descontada la retención. {matured ? "Venció" : "Vence"} el {shortDate(t.maturity)}, {relativeDay(t.maturity, today())}.
          </p>
        </>
      )}
      {cdt.renewed_from && (
        <p>
          <Link href={cdtPath(cdt.renewed_from)}>Viene de un CDT anterior</Link>
        </p>
      )}
      <div className="reconciliation card-detail">
        <div>
          {waiting && (
            <section aria-labelledby="t-pending">
              <h2 id="t-pending">Intereses por registrar</h2>
              <ul>
                {cdt.pending.map((p) => (
                  <li key={p.date} className="agenda-row">
                    <div>{shortDate(p.date)}</div>
                    <Amount value={p.interest.net} currency={currency} signed />
                    <div className="row-actions">
                      <button
                        type="button"
                        className="button"
                        aria-label={`Registrar intereses del ${shortDate(p.date)}`}
                        onClick={() => {
                          setPayment({ date: p.date, amount: p.interest.net });
                          setPaying(true);
                        }}
                      >
                        Registrar
                      </button>
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          )}
          <section aria-labelledby="t-earned">
            <h2 id="t-earned">{closing ? "Lo que fue" : "Ganancia"}</h2>
            <ul className="breakdown">
              {!closing && (
                <>
                  <Row name="Intereses hasta hoy" value={cdt.earned.gross} account={account} />
                  <Row name={`Retención del ${formatDecimal(t.withholding)} %`} value={cdt.earned.net - cdt.earned.gross} account={account} />
                  <Row name="Llevas ganado" value={cdt.earned.net} account={account} strong />
                  {cdt.next && <Row name={`Próximo pago, ${shortDate(cdt.next.date)}`} value={cdt.next.interest.net} account={account} />}
                  <Row name="Recibes al vencer" value={cdt.at_maturity} account={account} />
                </>
              )}
              <Row name="Capital" value={t.principal} account={account} />
            </ul>
          </section>
          <div className="actions">
            {matured && (
              <>
                <button type="button" className="button strong" disabled={waiting} onClick={() => setSheet("close")}>
                  Lo recibí
                </button>
                <button type="button" className="button" disabled={waiting} onClick={() => setSheet("renew")}>
                  Lo renové
                </button>
              </>
            )}
            {cdt.status === "active" && (
              <button type="button" className="button" disabled={waiting} onClick={() => setSheet("close")}>
                Terminó antes
              </button>
            )}
            {closing && !closing.renewed_into && (
              <button
                type="button"
                className="button"
                disabled={reopen.isPending}
                onClick={() => reopen.mutate(undefined, { onError: notifyError, onSuccess: () => notify("Cierre deshecho") })}
              >
                Deshacer el cierre
              </button>
            )}
            {!closing?.renewed_into && <DeleteButton name={cdt.name} pending={remove.isPending} onConfirm={() =>
              // The page is gone once it refreshes: this hangs from the promise, which outlives it.
              void remove.mutateAsync(undefined).then(() => {
                navigate(investmentPath(account.id), { replace: true });
                notify(`${cdt.name} eliminado`);
              }, notifyError)
            } />}
          </div>
          {matured && waiting && <p className="help">Registra primero los intereses pendientes.</p>}
        </div>
        <div>
          <section aria-labelledby="t-terms">
            <h2 id="t-terms">Condiciones</h2>
            <dl className="figures">
              <Figure name="Tasa E.A." value={`${formatDecimal(t.annual)} %`} />
              <Figure name="Abierto" value={shortDate(t.opened)} />
              <Figure name="Paga" value={PAYOUT_NAME[t.payout]} />
              <Figure name="Año de" value={`${t.day_count} días`} />
            </dl>
          </section>
          {cdt.received.length > 0 && (
            <section aria-labelledby="t-received">
              <h2 id="t-received">Intereses recibidos</h2>
              <ul className="breakdown">
                {cdt.received.map((r) => (
                  <Received key={r.date} cdt={cdt} received={r} account={account} />
                ))}
              </ul>
            </section>
          )}
        </div>
      </div>
      <CdtSheet cdt={cdt} renewing={sheet === "renew"} open={sheet === "edit" || sheet === "renew"} onClose={close} />
      <ReceiptSheet cdt={cdt} currency={currency} open={sheet === "close"} onClose={close} />
      {payment && <ReceiptSheet key={payment.date} cdt={cdt} currency={currency} payment={payment} open={paying} onClose={() => setPaying(false)} />}
    </>
  );
}

const Figure = ({ name, value }: { name: string; value: string }) => (
  <div>
    <dt>{name}</dt>
    <dd>{value}</dd>
  </div>
);

export function Row({ name, value, account, strong = false, signed = false }: { name: string; value: number; account: { currency: InvestmentAccount["currency"] }; strong?: boolean; signed?: boolean }) {
  const amount = <Amount value={value} currency={account.currency} signed={signed} />;
  return (
    <li>
      <span>{name}</span>
      {strong ? <strong>{amount}</strong> : amount}
    </li>
  );
}

function Received({ cdt, received: r, account }: { cdt: CdtView; received: ReceivedInterest; account: InvestmentAccount }) {
  const forget = useWrite(() => request<CdtView>("DELETE", `/cdts/${cdt.id}/payments/${r.date}`));
  return (
    <li>
      <span>{shortDate(r.received_on)}</span>
      <Amount value={r.amount} currency={account.currency} />
      {!cdt.closing && (
        <button
          type="button"
          className="button quiet"
          disabled={forget.isPending}
          aria-label={`Quitar los intereses del ${shortDate(r.date)}`}
          onClick={() => forget.mutate(undefined, { onError: notifyError, onSuccess: () => notify("Intereses quitados") })}
        >
          Quitar
        </button>
      )}
    </li>
  );
}

/** Deleting cannot be undone here: it asks once more in the same place. */
export function DeleteButton({ name, pending, onConfirm }: { name: string; pending: boolean; onConfirm: () => void }) {
  const [asking, setAsking] = useState(false);
  if (!asking) {
    return (
      <button type="button" className="button danger" onClick={() => setAsking(true)}>
        Eliminar
      </button>
    );
  }
  return (
    <>
      <button type="button" className="button danger wrap" disabled={pending} onClick={onConfirm}>
        Sí, eliminar {name}
      </button>
      <button type="button" className="button quiet" onClick={() => setAsking(false)}>
        No
      </button>
    </>
  );
}
