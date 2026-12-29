import { useState, type FormEvent } from "react";
import type { Account } from "../../../../api/types/accounts/Account";
import type { Candidate } from "../../../../api/types/schedules/Candidate";
import type { Currency } from "../../../../api/types/shared/Currency";
import type { Resolution } from "../../../../api/types/schedules/Resolution";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { shortDate, today } from "../../../../shared/lib/dates.ts";
import { format, parseAmount, toInput } from "../../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import type { OpenDate } from "../../model/schedules.ts";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

type Props = { schedule: Schedule; occurrence: OpenDate; accounts: Account[]; pending: boolean; error: unknown; onSubmit: (r: Resolution) => void };

export function ConfirmForm({ schedule: s, occurrence: o, accounts, pending, error, onSubmit }: Props) {
  const [amount, setAmount] = useState(toInput(o.amount));
  const [date, setDate] = useState(o.date < today() ? o.date : today());
  // In a subscription another amount is a new price. In a bill, just that month's.
  const [update, setUpdate] = useState(s.subscription);
  const [submitted, setSubmitted] = useState(false);
  const value = parseAmount(amount);
  const difference = (value ?? 0) - o.amount;
  const candidate = o.candidate;
  const closed = accounts.find((a) => [s.account_id, s.to_account_id].includes(a.id) && a.closed_until && date <= a.closed_until);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!value) return;
    onSubmit({ action: "record", date, amount: value, update_price: difference !== 0 && update });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {candidate && (
        <Similar
          candidate={candidate}
          currency={s.currency}
          pending={pending}
          onLink={() => onSubmit({ action: "link", transaction_id: candidate.transaction_id, update_price: s.subscription && candidate.amount !== o.amount })}
        />
      )}
      <Field
        className="large"
        label={tr("Monto")}
        error={submitted && !value ? tr("Escribe el monto.") : undefined}
        help={value && difference ? gapText(difference, s.currency) : undefined}
      >
        {(a) => <AmountInput {...a} currency={s.currency} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      {Boolean(value && difference) && (
        <label className="check">
          <input type="checkbox" checked={update} onChange={(e) => setUpdate(e.target.checked)} />
          {tr("Usar este monto de ahora en adelante")}
        </label>
      )}
      <Field label={tr("Fecha")} help={closed ? tr("{name}: cuadrada hasta el {date}. Guardar aquí puede cambiar ese saldo.", { name: closed.name, date: shortDate(closed.closed_until!) }) : undefined}>
        {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
      </Field>
      <SheetFoot error={error} pending={pending} label={candidate ? tr("Registrar otro") : tr("Registrar")} />
    </form>
  );
}

const gapText = (cents: number, currency: Currency) =>
  cents > 0 ? tr("Son {amount} más que lo previsto.", { amount: format(cents, currency) }) : tr("Son {amount} menos que lo previsto.", { amount: format(-cents, currency) });

const Similar = ({ candidate, currency, pending, onLink }: { candidate: Candidate; currency: Currency; pending: boolean; onLink: () => void }) => (
  <div className="change-notice">
    <p>
      {rich("Ya hay un movimiento parecido: {name}, {amount}, del {date}.", {
        name: candidate.description || tr("sin descripción"),
        amount: <Amount value={candidate.amount} currency={currency} />,
        date: <Day date={candidate.date} />,
      })}
    </p>
    <button type="button" className="button" disabled={pending} onClick={onLink}>
      {tr("Es ese mismo")}
    </button>
  </div>
);
