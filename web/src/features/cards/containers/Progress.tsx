import { inInstallments } from "../../installments/model/installments.ts";
import { PurchaseRow } from "../../../shared/ui/blocks/PurchaseRow.tsx";
import type { CardProgress } from "../../../api/types/CardProgress";
import type { CardSummary } from "../../../api/types/CardSummary";
import { today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useRecord } from "../../transactions/containers/RecordSheet.tsx";
import { NextCutoffs } from "../ui/NextCutoffs.tsx";
import { Purchases } from "../ui/Purchases.tsx";
import { CutoffDetail } from "./CutoffDetail.tsx";
import { Simulator } from "./Simulator.tsx";

/** The cutoffs of a card that is configured. */
export function Progress({ summary, detail }: { summary: CardSummary; detail: CardProgress }) {
  const { currency, account_id: id, status } = summary;
  const [last, ...older] = detail.closed;
  const { next, later, purchases } = detail;
  const long = purchases.filter(inInstallments);
  const single = purchases.filter((p) => !inInstallments(p));
  const record = useRecord();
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
              onClick={() =>
                record(undefined, { kind: "transfer", amount: status!.minimum_pending || summary.debt, to_account_id: id, date: today(), description: `Pago ${summary.name}` })
              }
            >
              Registrar un pago
            </button>
          )}
        </section>
        <NextCutoffs next={next} later={later} currency={currency} />
      </div>
      <div>
        {summary.debt > 0 && <Simulator id={id} currency={currency} next={next} purchases={purchases} minimum={status!.minimum_pending} />}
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
                  <Day date={c.bill.cutoff} />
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
