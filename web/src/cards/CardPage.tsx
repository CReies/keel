import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useCard } from "../api/queries.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { CardProgress } from "../api/types/CardProgress";
import type { CardSummary } from "../api/types/CardSummary";
import type { CardView } from "../api/types/CardView";
import type { Currency } from "../api/types/Currency";
import type { CardCutoff } from "../api/types/CardCutoff";
import type { PendingPurchase } from "../api/types/PendingPurchase";
import { shortDate, today } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { useSearch } from "../shared/lib/route.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { transactionsPath } from "../transactions/model.ts";
import { useRecord } from "../transactions/RecordSheet.tsx";
import { inInstallments } from "../installments/model.ts";
import { PurchaseRow } from "../installments/PurchaseRow.tsx";
import { missingText } from "./model.ts";
import { SettingsSheet } from "./SettingsSheet.tsx";
import { Simulator } from "./Simulator.tsx";
import { StatementSheet } from "./StatementSheet.tsx";
import { BreakdownList, LimitBar, LimitFoot } from "./ui.tsx";

export function CardPage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useCard(id);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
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
          <p className="muted">Cupo disponible</p>
          <BigFigure className="grand-total" value={status.available} currency={currency} />
          <LimitBar cards={[summary]} />
          <LimitFoot limit={status.credit_limit} available={status.available} currency={currency} />
          {status.missing_rates.length > 0 && (
            <div className="hint" role="note">
              <p>{missingText(status.missing_rates)}</p>
              <button type="button" className="button" onClick={() => setConfiguring(true)}>
                Agregar la tasa
              </button>
            </div>
          )}
          <Progress summary={summary} detail={detail} />
        </>
      ) : (
        <div className="empty">
          <p>
            Debes <Amount value={summary.debt} currency={currency} />. Escribe el cupo, el corte y el pago para calcular cada mínimo, o importa un extracto de la tarjeta.
          </p>
          <div className="actions">
            <button type="button" className="button strong" onClick={() => setConfiguring(true)}>
              Configurar tarjeta
            </button>
            <Link className="button" href="/importar">
              Importar
            </Link>
          </div>
        </div>
      )}
      <SettingsSheet id={id} currency={currency} settings={settings} open={configuring} onClose={() => setConfiguring(false)} />
    </>
  );
}

function Progress({ summary, detail }: { summary: CardSummary; detail: CardProgress }) {
  const { currency, account_id: id, status } = summary;
  const [last, ...older] = detail.closed;
  const { next, later, purchases } = detail;
  const record = useRecord();
  const long = purchases.filter(inInstallments);
  const single = purchases.filter((p) => !inInstallments(p));
  return (
    <div className="reconciliation card-detail">
      <div>
        <section aria-labelledby="t-last">
          <h2 id="t-last">Último corte</h2>
          {last ? <CutoffDetail id={id} cutoff={last} currency={currency} pending={status!.minimum_pending} /> : <p className="muted">Todavía no hay cortes.</p>}
          {summary.debt > 0 && (
            <button
              type="button"
              className="button strong"
              onClick={() => record(undefined, { kind: "transfer", amount: status!.minimum_pending || summary.debt, to_account_id: id, date: today(), description: `Pago ${summary.name}` })}
            >
              Registrar un pago
            </button>
          )}
        </section>
        <section aria-labelledby="t-next">
          <h2 id="t-next">Próximo corte, {shortDate(next.cutoff)}</h2>
          <p className="muted">Con lo comprado hasta hoy y si pagas el mínimo a tiempo.</p>
          <Figures minimum={next.minimum} total={next.total} due={next.due} currency={currency} />
          <BreakdownList breakdown={next.breakdown} currency={currency} />
          {later.length > 0 && (
            <details>
              <summary>Los cortes siguientes ({later.length})</summary>
              <ul className="breakdown">
                {later.map((l) => (
                  <li key={l.cutoff}>
                    <span>
                      {shortDate(l.cutoff)}
                      {l.interest > 0 && <span className="muted">, con <Amount value={l.interest} currency={currency} /> de intereses</span>}
                    </span>
                    <Amount value={l.minimum} currency={currency} />
                  </li>
                ))}
              </ul>
            </details>
          )}
        </section>
      </div>
      <div>
        {long.length > 0 && (
          <section aria-labelledby="t-installments">
            <h2 id="t-installments">Compras a cuotas</h2>
            <ul>
              {long.map((p) => (
                <PurchaseRow key={p.transaction_id} purchase={p} currency={currency} />
              ))}
            </ul>
          </section>
        )}
        {summary.debt > 0 && <Simulator id={id} currency={currency} next={next} purchases={purchases} minimum={status!.minimum_pending} />}
        <section aria-labelledby="t-purchases">
          <h2 id="t-purchases">{long.length ? "Compras a 1 cuota por pagar" : "Compras por pagar"}</h2>
          <Purchases list={single} currency={currency} none={long.length ? "No debes ninguna compra a 1 cuota." : "No debes ninguna compra."} />
        </section>
        {older.length > 0 && (
          <section aria-labelledby="t-older">
            <h2 id="t-older">Cortes anteriores</h2>
            {older.map((c) => (
              <details key={c.bill.cutoff} className="sum-group">
                <summary className="line">
                  <span>{shortDate(c.bill.cutoff)}</span>
                  <Amount value={(c.real ?? c.bill).minimum} currency={currency} />
                </summary>
                <CutoffDetail id={id} cutoff={c} currency={currency} />
              </details>
            ))}
          </section>
        )}
      </div>
    </div>
  );
}

function Figures({ minimum, total, due, currency }: { minimum: number; total: number; due: string; currency: Currency }) {
  return (
    <dl className="figures">
      <div>
        <dt>Pago mínimo</dt>
        <dd><Amount value={minimum} currency={currency} /></dd>
      </div>
      <div>
        <dt>Pago total</dt>
        <dd><Amount value={total} currency={currency} /></dd>
      </div>
      <div>
        <dt>Fecha límite</dt>
        <dd>{shortDate(due)}</dd>
      </div>
    </dl>
  );
}

/** The bank's figures rule when known. Keel's stay next to them with the difference. */
function CutoffDetail({ id, cutoff: { bill, real, unrecorded }, currency, pending }: { id: string; cutoff: CardCutoff; currency: Currency; pending?: number }) {
  const [typing, setTyping] = useState(false);
  const path = `/cards/${id}/statements/${bill.cutoff}`;
  const record = useWrite(() => request<CardView>("POST", `${path}/costs`));
  const remove = useWrite(() => request<CardView>("DELETE", path));
  const shown = real ?? bill;
  const missing = missingText(bill.missing_rates);
  return (
    <div className="cutoff">
      <p className="muted">
        {shortDate(bill.cutoff)}. {real ? "Valores del extracto." : "Calculado por Keel."}
      </p>
      <Figures minimum={shown.minimum} total={shown.total} due={shown.due} currency={currency} />
      {pending !== undefined && (
        <p className={pending ? "" : "matches"}>
          {pending ? <>Falta pagar <strong><Amount value={pending} currency={currency} /></strong> del mínimo.</> : "El mínimo está pagado."}
        </p>
      )}
      {real?.alternative ? (
        <p className="muted">
          Con <Amount value={real.alternative} currency={currency} /> evitas la mora, según el banco.
        </p>
      ) : null}
      {real ? (
        <details>
          <summary>Comparar con lo calculado</summary>
          <Difference bill={bill} real={real} currency={currency} />
          <h3>Desglose calculado</h3>
          <BreakdownList breakdown={bill.breakdown} currency={currency} />
        </details>
      ) : (
        <BreakdownList breakdown={bill.breakdown} currency={currency} />
      )}
      {missing && !real && <p className="help">{missing}</p>}
      <div className="actions">
        {unrecorded > 0 && (
          <button
            type="button"
            className="button"
            disabled={record.isPending}
            onClick={() => record.mutate(undefined, { onSuccess: () => notify("Intereses y cargos registrados"), onError: notifyError })}
          >
            Registrar <Amount value={unrecorded} currency={currency} /> de intereses y cargos
          </button>
        )}
        {!real?.imported && (
          <button type="button" className="button" onClick={() => setTyping(true)}>
            {real ? "Corregir los valores del extracto" : "Escribir los valores del extracto"}
          </button>
        )}
        {real && !real.imported && (
          <button
            type="button"
            className="button quiet"
            disabled={remove.isPending}
            onClick={() => remove.mutate(undefined, { onSuccess: () => notify("Valores del extracto quitados"), onError: notifyError })}
          >
            Quitarlos
          </button>
        )}
      </div>
      <StatementSheet id={id} bill={bill} real={real} open={typing} onClose={() => setTyping(false)} />
    </div>
  );
}

function Difference({ bill, real, currency }: { bill: CardCutoff["bill"]; real: NonNullable<CardCutoff["real"]>; currency: Currency }) {
  const interest = bill.breakdown.interest + bill.breakdown.late_interest;
  const rows = [
    ["Mínimo", real.minimum, bill.minimum],
    ["Total", real.total, bill.total],
    ["Intereses", real.interest + real.late_interest, interest],
  ] as const;
  const same = rows.every(([, a, b]) => a === b);
  const missing = missingText(bill.missing_rates);
  return (
    <>
      {same ? (
        <p className="matches">Lo calculado coincide con el extracto.</p>
      ) : (
        <ul className="breakdown">
          {rows.map(([name, bank, keel]) => (
            <li key={name}>
              <span>
                {name}
                <span className="status muted">
                  Banco <Amount value={bank} currency={currency} />, Keel <Amount value={keel} currency={currency} />
                </span>
              </span>
              {bank === keel ? <span className="muted">Igual</span> : <Amount value={bank - keel} currency={currency} signed />}
            </li>
          ))}
        </ul>
      )}
      {!same && real.follows_gap && <p className="help">Falta el extracto anterior: Keel no conoce todas las compras que siguen en cuotas.</p>}
      {!same && missing && <p className="help">{missing}</p>}
      {!same && <p className="help">Desde este corte se sigue con los valores del banco.</p>}
    </>
  );
}

const SHOWN = 8;

function Purchases({ list, currency, none }: { list: PendingPurchase[]; currency: Currency; none: string }) {
  const [all, setAll] = useState(false);
  if (!list.length) return <p className="muted">{none}</p>;
  return (
    <>
      <ul>
        {(all ? list : list.slice(0, SHOWN)).map((p) => (
          <li key={p.transaction_id} className="line">
            <span>
              {p.description || "Compra"}
              <span className="status muted">{shortDate(p.date)}</span>
            </span>
            <Amount value={p.pending} currency={currency} />
          </li>
        ))}
      </ul>
      {list.length > SHOWN && (
        <button type="button" className="button quiet" onClick={() => setAll(!all)}>
          {all ? "Ver menos" : `Ver las ${list.length} compras`}
        </button>
      )}
    </>
  );
}
