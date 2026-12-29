import type { Currency } from "../../../api/types/shared/Currency";
import { useState, type FormEvent } from "react";
import type { Bill } from "../../../api/types/cards/Bill";
import type { RealStatement } from "../../../api/types/cards/RealStatement";
import type { StatementInput } from "../../../api/types/cards/StatementInput";
import { today } from "../../../shared/lib/dates.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** Empty, there was none. */
const optional = (text: string) => (text ? parseAmount(text) : 0);

type Props = { currency: Currency; bill: Bill; real: RealStatement | null; pending: boolean; error: unknown; onSubmit: (d: StatementInput & { cutoff: string }) => void };

export function StatementForm({ currency, bill, real, pending, error, onSubmit }: Props) {
  const [cutoff, setCutoff] = useState(bill.cutoff);
  const [due, setDue] = useState(real?.due ?? bill.due);
  const [minimum, setMinimum] = useState(real ? toInput(real.minimum) : "");
  const [total, setTotal] = useState(real ? toInput(real.total) : "");
  const [interest, setInterest] = useState(real ? toInput(real.interest) : "");
  const [late, setLate] = useState(real?.late_interest ? toInput(real.late_interest) : "");
  const [submitted, setSubmitted] = useState(false);
  const wrong = (text: string) => (submitted && parseAmount(text) === null ? tr("Escribe el monto.") : undefined);
  const unreadable = (text: string) => (submitted && optional(text) === null ? tr("Ese monto no se puede leer.") : undefined);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    const [m, t, i, l] = [parseAmount(minimum), parseAmount(total), optional(interest), optional(late)];
    if (m === null || t === null || i === null || l === null) return;
    onSubmit({ cutoff, due, minimum: m, total: t, interest: i, late_interest: l });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <div className="pair">
        <Field label={tr("Fecha de corte")}>
          {(a) => <input {...a} type="date" max={today()} disabled={Boolean(real)} value={cutoff} onChange={(e) => e.target.value && setCutoff(e.target.value)} />}
        </Field>
        <Field label={tr("Fecha límite de pago")}>
          {(a) => <input {...a} type="date" value={due} onChange={(e) => e.target.value && setDue(e.target.value)} />}
        </Field>
      </div>
      <Field label={tr("Pago mínimo")} error={wrong(minimum)}>
        {(a) => <AmountInput {...a} currency={currency} value={minimum} onChange={setMinimum} placeholder="0" />}
      </Field>
      <Field label={tr("Pago total")} help={tr("Con signo menos si es saldo a favor.")} error={wrong(total)}>
        {(a) => <AmountInput {...a} currency={currency} value={total} onChange={setTotal} signed placeholder="0" />}
      </Field>
      <div className="pair">
        <Field label={tr("Intereses corrientes")} error={unreadable(interest)}>
          {(a) => <AmountInput {...a} currency={currency} value={interest} onChange={setInterest} placeholder="0" />}
        </Field>
        <Field label={tr("Intereses de mora")} error={unreadable(late)}>
          {(a) => <AmountInput {...a} currency={currency} value={late} onChange={setLate} placeholder="0" />}
        </Field>
      </div>
      <SheetFoot error={error} pending={pending} label={tr("Guardar valores")} />
    </form>
  );
}
