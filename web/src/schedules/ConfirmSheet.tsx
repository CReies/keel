import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import type { Schedule } from "../api/types/Schedule";
import { shortDate, today } from "../shared/lib/dates.ts";
import { format, parseAmount, toInput } from "../shared/lib/money.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { useResolve } from "./actions.ts";
import type { OpenDate } from "./rows.tsx";

type Props = { schedule: Schedule; occurrence: OpenDate; open: boolean; onClose: () => void };

/** Records one date, with the amount and the day it really had. */
export function ConfirmSheet(p: Props) {
  return (
    <Sheet title={`Registrar ${p.schedule.name}`} open={p.open} onClose={p.onClose}>
      <EditForm {...p} />
    </Sheet>
  );
}

function EditForm({ schedule: s, occurrence: o, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const [amount, setAmount] = useState(toInput(o.amount));
  const [date, setDate] = useState(o.date < today() ? o.date : today());
  // In a subscription another amount is a new price. In a bill, just that month's.
  const [update, setUpdate] = useState(s.subscription);
  const [submitted, setSubmitted] = useState(false);
  const { resolve, pending, error } = useResolve(s, o.date);
  const value = parseAmount(amount);
  const difference = (value ?? 0) - o.amount;
  const candidate = o.candidate;
  const closed = accounts.find((a) => [s.account_id, s.to_account_id].includes(a.id) && a.closed_until && date <= a.closed_until);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!value) return;
    resolve({ action: "record", date, amount: value, update_price: difference !== 0 && update }, onClose);
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {candidate && (
        <div className="change-notice">
          <p>
            Ya hay un movimiento parecido: {candidate.description || "sin descripción"}, <Amount value={candidate.amount} currency={s.currency} />, del {shortDate(candidate.date)}.
          </p>
          <button
            type="button"
            className="button"
            disabled={pending}
            onClick={() => resolve({ action: "link", transaction_id: candidate.transaction_id, update_price: s.subscription && candidate.amount !== o.amount }, onClose)}
          >
            Es ese mismo
          </button>
        </div>
      )}
      <Field
        className="large"
        label="Monto"
        error={submitted && !value ? "Escribe el monto." : undefined}
        help={value && difference ? `Son ${format(Math.abs(difference), s.currency)} ${difference > 0 ? "más" : "menos"} que lo previsto.` : undefined}
      >
        {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      {Boolean(value && difference) && (
        <label className="check">
          <input type="checkbox" checked={update} onChange={(e) => setUpdate(e.target.checked)} />
          Usar este monto de ahora en adelante
        </label>
      )}
      <Field label="Fecha" help={closed ? `${closed.name}: cuadrada hasta el ${shortDate(closed.closed_until!)}. Guardar aquí puede cambiar ese saldo.` : undefined}>
        {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
      </Field>
      <footer className="sheet-foot">
        {error && (
          <p className="error" role="alert">
            {messageOf(error)}
          </p>
        )}
        <button className="button strong" disabled={pending}>
          {pending ? "Guardando…" : candidate ? "Registrar otro" : "Registrar"}
        </button>
      </footer>
    </form>
  );
}
