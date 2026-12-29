import { useState } from "react";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { Currency } from "../../../../api/types/shared/Currency";
import { shortDate } from "../../../../shared/lib/dates.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import type { DuePayment } from "../../model/investments.ts";
import { ReceiptSheet } from "./ReceiptSheet.tsx";
import { tr } from "../../../../shared/language/tr.ts";

/** Interest whose day arrived. The sheet that asks how much came outlives the last one, to close on its own. */
export function Pending({ cdt, currency }: { cdt: CdtView; currency: Currency }) {
  const [payment, setPayment] = useState<DuePayment>();
  const [paying, setPaying] = useState(false);
  return (
    <>
      {cdt.pending.length > 0 && (
        <section aria-labelledby="t-pending">
          <h2 id="t-pending">{tr("Intereses por registrar")}</h2>
          <ul>
            {cdt.pending.map((p) => (
              <li key={p.date} className="agenda-row">
                <div>
                  <Day date={p.date} />
                </div>
                <Amount value={p.interest.net} currency={currency} signed />
                <div className="row-actions">
                  <button
                    type="button"
                    className="button"
                    aria-label={tr("Registrar intereses del {date}", { date: shortDate(p.date) })}
                    onClick={() => {
                      setPayment({ date: p.date, amount: p.interest.net });
                      setPaying(true);
                    }}
                  >
                    {tr("Registrar")}
                  </button>
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}
      {payment && <ReceiptSheet key={payment.date} cdt={cdt} currency={currency} payment={payment} open={paying} onClose={() => setPaying(false)} />}
    </>
  );
}
