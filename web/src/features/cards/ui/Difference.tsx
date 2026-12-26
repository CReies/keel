import type { CardCutoff } from "../../../api/types/CardCutoff";
import type { Currency } from "../../../api/types/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { missingText } from "../model/cards.ts";

/** What the bank charged next to what Keel calculated. */
export function Difference({ bill, real, currency }: { bill: CardCutoff["bill"]; real: NonNullable<CardCutoff["real"]>; currency: Currency }) {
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
        <dl className="breakdown">
          {rows.map(([name, bank, keel]) => (
            <Pair
              key={name}
              name={
                <>
                  {name}
                  <span className="status muted">
                    Banco <Amount value={bank} currency={currency} />, Keel <Amount value={keel} currency={currency} />
                  </span>
                </>
              }
            >
              {bank === keel ? <span className="muted">Igual</span> : <Amount value={bank - keel} currency={currency} signed />}
            </Pair>
          ))}
        </dl>
      )}
      {!same && real.follows_gap && <p className="help">Falta el extracto anterior: Keel no conoce todas las compras que siguen en cuotas.</p>}
      {!same && missing && <p className="help">{missing}</p>}
      {!same && <p className="help">Desde este corte se sigue con los valores del banco.</p>}
    </>
  );
}
