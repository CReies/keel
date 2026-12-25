import { useEffect, useState } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { useSimulation } from "../features/cards/facades/cards.ts";
import type { Bill } from "../api/types/Bill";
import type { Currency } from "../api/types/Currency";
import type { PendingPurchase } from "../api/types/PendingPurchase";
import type { Simulation } from "../api/types/Simulation";
import { shortDate, today } from "../shared/lib/dates.ts";
import { parseAmount, pluralize, toInput } from "../shared/lib/money.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { missingText } from "./model.ts";

/** What paying an amount would do. Nothing is saved. */
export function Simulator({ id, currency, next, purchases, minimum }: { id: string; currency: Currency; next: Bill; purchases: PendingPurchase[]; minimum: number }) {
  const [text, setText] = useState("");
  const [date, setDate] = useState(today);
  const [target, setTarget] = useState("");
  const amount = parseAmount(text);
  const [asked, ask] = useState<{ amount: number; date: string; target: string } | null>(null);
  useEffect(() => {
    const t = setTimeout(() => ask(amount ? { amount, date, target } : null), 300);
    return () => clearTimeout(t);
  }, [amount, date, target]);
  const q = useSimulation(id, asked);
  const deferred = purchases.filter((p) => p.installments_left > 0);
  return (
    <section aria-labelledby="t-simulate" className="simulator">
      <h2 id="t-simulate">Simular un pago</h2>
      <div className="pair">
        <Field label="Si pago">
          {(a) => <AmountInput {...a} value={text} onChange={setText} placeholder="0" />}
        </Field>
        <Field label="El día">
          {(a) => <input {...a} type="date" min={today()} max={next.cutoff} value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
        </Field>
      </div>
      {deferred.length > 0 && (
        <Field label="Lo que sobre del mínimo abona a">
          {(a) => (
            <select {...a} value={target} onChange={(e) => setTarget(e.target.value)}>
              <option value="">Lo que decida el banco</option>
              {deferred.map((p) => (
                <option key={p.transaction_id} value={p.transaction_id}>
                  {p.description || "Compra"}, {shortDate(p.date)}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
      {!text && minimum > 0 && (
        <button type="button" className="button" onClick={() => setText(toInput(minimum))}>
          Probar con el mínimo
        </button>
      )}
      <div role="status" className="verdict">
        {text && asked && (q.isError ? <p className="error">{messageOf(q.error)}</p> : q.data && <Result s={q.data} currency={currency} />)}
      </div>
    </section>
  );
}

function Result({ s, currency }: { s: Simulation; currency: Currency }) {
  const saved = s.future_interest_with_minimum - s.future_interest;
  const sooner = s.cutoffs_left_with_minimum - s.cutoffs_left;
  const missing = missingText(s.missing_rates);
  return (
    <>
      {s.shortfall > 0 ? (
        <p className="error">
          Te faltan <Amount value={s.shortfall} currency={currency} /> para el mínimo.{" "}
          {s.covers_alternative ? "Alcanza el pago alternativo: no hay mora." : "Lo que falte queda en mora."}
        </p>
      ) : (
        <p className="matches">{s.minimum_pending > 0 ? "Cubre el mínimo." : "No había mínimo pendiente."}</p>
      )}
      <ul className="breakdown">
        {s.prepaid > 0 && <Line name="Abona a cuotas futuras" value={s.prepaid} currency={currency} />}
        {s.credit > 0 && <Line name="Queda a favor" value={s.credit} currency={currency} />}
        {s.late_interest > 0 && <Line name="Mora en el próximo corte" value={s.late_interest} currency={currency} />}
        <Line name="Deuda después del pago" value={s.debt_after} currency={currency} />
        {s.next && <Line name={`Mínimo del ${shortDate(s.next.cutoff)}`} value={s.next.minimum} currency={currency} />}
        <Line name="Intereses hasta terminar" value={s.future_interest} currency={currency} />
      </ul>
      <p className="muted">
        {s.cutoffs_left ? `Terminas de pagar en ${pluralize(s.cutoffs_left, "corte")}.` : "No queda nada por cobrar."}
        {(saved > 0 || sooner > 0) && " Frente a pagar solo el mínimo,"}
        {saved > 0 && <> ahorras <Amount value={saved} currency={currency} /> de intereses</>}
        {saved > 0 && sooner > 0 && " y"}
        {sooner > 0 && ` terminas ${pluralize(sooner, "corte")} antes`}
        {(saved > 0 || sooner > 0) && "."}
      </p>
      {missing && <p className="help">{missing}</p>}
    </>
  );
}

const Line = ({ name, value, currency }: { name: string; value: number; currency: Currency }) => (
  <li>
    <span>{name}</span>
    <Amount value={value} currency={currency} />
  </li>
);
