import { useState, type FormEvent } from "react";
import type { Account } from "../../../../api/types/accounts/Account";
import type { Currency } from "../../../../api/types/shared/Currency";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import { today } from "../../../../shared/lib/dates.ts";
import { parseAmount, toInput } from "../../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import type { DuePayment } from "../../model/investments.ts";
import { MoneyAccount } from "../MoneyAccount.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = {
  cdt: CdtView;
  currency: Currency;
  /** Of the interest. Without it, the end of the CDT. */
  payment?: DuePayment | undefined;
  options: Account[];
  pending: boolean;
  error: unknown;
  onSubmit: (r: { date: string; amount: number; to: string }) => void;
};

export function ReceiptForm({ cdt, currency, payment, options, pending, error, onSubmit }: Props) {
  const due = payment?.date ?? cdt.terms.maturity;
  const [amount, setAmount] = useState(toInput(payment?.amount ?? cdt.at_maturity));
  const [date, setDate] = useState(due < today() ? due : today());
  const [chosen, setChosen] = useState<string>();
  const [submitted, setSubmitted] = useState(false);
  const to = chosen ?? options[0]?.id ?? "";
  const value = parseAmount(amount);
  const early = !payment && date < cdt.terms.maturity;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (value) onSubmit({ date, amount: value, to });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field
        className="large"
        label={payment ? tr("Recibiste") : tr("Recibiste, con el capital")}
        error={submitted && !value ? tr("Escribe cuánto recibiste.") : undefined}
        help={tr("Es un cálculo, ya descontada la retención. Cámbialo por lo que dice el banco.")}
      >
        {(a) => <AmountInput {...a} currency={currency} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <PastDate label={tr("Fecha")} value={date} onChange={setDate} help={early ? tr("Es antes del vencimiento.") : undefined} />
      <MoneyAccount label={tr("El dinero llegó a")} stays={tr("Se quedó en la cuenta de inversión")} options={options} value={to} onChange={setChosen} />
      <SheetFoot error={error} pending={pending} label={tr("Registrar")} />
    </form>
  );
}
