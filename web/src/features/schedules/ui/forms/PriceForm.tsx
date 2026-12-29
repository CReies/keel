import { useState, type FormEvent } from "react";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { today } from "../../../../shared/lib/dates.ts";
import { parseAmount, toInput } from "../../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { currencyName } from "../../../../shared/lib/money/currencies.ts";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { schedule: Schedule; pending: boolean; error: unknown; onSubmit: (d: { amount: number; from: string }) => void };

export function PriceForm({ schedule: s, pending, error, onSubmit }: Props) {
  const [amount, setAmount] = useState(toInput(s.amount));
  const [from, setFrom] = useState(s.pending[0]?.date ?? s.next?.date ?? today());
  const [submitted, setSubmitted] = useState(false);
  const value = parseAmount(amount);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (value) onSubmit({ amount: value, from });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field className="large" label={tr("Nuevo monto en {currency}", { currency: currencyName(s.currency) })} error={submitted && !value ? tr("Escribe el monto.") : undefined}>
        {(a) => <AmountInput {...a} currency={s.currency} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <Field label={tr("Desde")} help={tr("Lo que ya está registrado no cambia.")}>
        {(a) => <input {...a} type="date" max="2100-12-31" value={from} onChange={(e) => e.target.value && setFrom(e.target.value)} />}
      </Field>
      <SheetFoot error={error} pending={pending} label={tr("Cambiar monto")} />
    </form>
  );
}
