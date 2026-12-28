import { useState, type FormEvent } from "react";
import type { Currency } from "../../../api/types/Currency";
import { format, parseAmount, toInput } from "../../../shared/lib/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";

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
        label="Efectivo que muestra la plataforma"
        error={value === null ? "Ese monto no se puede leer." : undefined}
        help={difference ? `Se guarda un ajuste de ${format(difference, currency, true)}. No cuenta como ganancia, gasto ni ingreso.` : "Es lo que no está invertido."}
      >
        {(a) => <AmountInput {...a} currency={currency} value={text} onChange={setText} signed placeholder="0" />}
      </Field>
      <SheetFoot error={error} pending={pending} label="Guardar" />
    </form>
  );
}
