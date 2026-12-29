import { useState, type FormEvent } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import { format, parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { cash: number; currency: Currency; pending: boolean; error: unknown; onSubmit: (difference: number) => void };

export function CashForm({ cash, currency, pending, error, onSubmit }: Props) {
  const [text, setText] = useState(toInput(cash));
  const value = parseAmount(text);
  const difference = value === null ? 0 : value - cash;
  function submit(e: FormEvent) {
    e.preventDefault();
    if (value !== null) onSubmit(difference);
  }
  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field
        className="large"
        label={tr("Efectivo que muestra la plataforma")}
        error={value === null ? tr("Ese monto no se puede leer.") : undefined}
        help={difference ? tr("Se guarda un ajuste de {amount}. No cuenta como ganancia, gasto ni ingreso.", { amount: format(difference, currency, true) }) : tr("Es lo que no está invertido.")}
      >
        {(a) => <AmountInput {...a} currency={currency} value={text} onChange={setText} signed placeholder="0" />}
      </Field>
      <SheetFoot error={error} pending={pending} label={tr("Guardar")} />
    </form>
  );
}
