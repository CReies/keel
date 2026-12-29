import { useEffect, useState } from "react";
import type { Bill } from "../../../api/types/cards/Bill";
import type { Currency } from "../../../api/types/shared/Currency";
import type { PendingPurchase } from "../../../api/types/cards/PendingPurchase";
import { shortDate, today } from "../../../shared/lib/dates.ts";
import { messageOf } from "../../../shared/lib/errors.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { useSimulation } from "../facades/cards.ts";
import { SimulationResult } from "../ui/SimulationResult.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { id: string; currency: Currency; next: Bill; purchases: PendingPurchase[]; minimum: number };

/** What paying an amount would do. Nothing is saved. */
export function Simulator({ id, currency, next, purchases, minimum }: Props) {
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
      <h2 id="t-simulate">{tr("Simular un pago")}</h2>
      <div className="pair">
        <Field label={tr("Si pago")}>
          {(a) => <AmountInput {...a} currency={currency} value={text} onChange={setText} placeholder="0" />}
        </Field>
        <Field label={tr("El día")}>
          {(a) => <input {...a} type="date" min={today()} max={next.cutoff} value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
        </Field>
      </div>
      {deferred.length > 0 && (
        <Field label={tr("Lo que sobre del mínimo abona a")}>
          {(a) => (
            <select {...a} value={target} onChange={(e) => setTarget(e.target.value)}>
              <option value="">{tr("Lo que decida el banco")}</option>
              {deferred.map((p) => (
                <option key={p.transaction_id} value={p.transaction_id}>
                  {p.description || tr("Compra")}, {shortDate(p.date)}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
      {!text && minimum > 0 && (
        <button type="button" className="button" onClick={() => setText(toInput(minimum))}>
          {tr("Probar con el mínimo")}
        </button>
      )}
      <div aria-live="polite" aria-atomic="true" className="verdict">
        {text && asked && q.isError && <p className="error">{messageOf(q.error)}</p>}
        {text && asked && !q.isError && q.data && <SimulationResult simulation={q.data} currency={currency} />}
      </div>
    </section>
  );
}
