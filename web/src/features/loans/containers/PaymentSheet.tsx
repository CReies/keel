import { useState, type FormEvent } from "react";
import type { Loan } from "../../../api/types/loans/Loan";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { today } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { format, parseAmount } from "../../../shared/lib/money/money.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { isDuplicate, usePayLoan } from "../facades/loans.ts";
import { useMoney } from "../facades/money.ts";
import { InterestField } from "../ui/InterestField.tsx";
import { MoneyFields } from "./MoneyFields.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { loan: Loan; onClose: () => void };

export function PaymentSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Registrar abono")} open={open} onClose={p.onClose}>
      <PaymentForm {...p} />
    </Sheet>
  );
}

/** What the bank moved. */
function paidIn(m: Transaction | undefined) {
  const amount = m?.entries.find((e) => e.role === "main")?.amount;
  return amount === undefined ? null : Math.abs(amount);
}

function PaymentForm({ loan: l, onClose }: Props) {
  const borrowed = l.direction === "borrowed";
  const [interestId] = useState(newId);
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(today);
  const [interest, setInterest] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const money = useMoney(l.currency);
  const save = usePayLoan(l.id);
  const value = money.existing ? paidIn(money.draft.movement) : parseAmount(amount);
  const cost = interest ? parseAmount(interest) : 0;
  const missing = money.existing ? tr("Elige el movimiento.") : tr("Elige una cuenta o un movimiento.");
  const errors = {
    amount: money.existing || value ? undefined : tr("Escribe cuánto."),
    interest: cost === null ? tr("Ese monto no se puede leer.") : undefined,
    money: money.money ? undefined : missing,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);
  const left = value && cost !== null ? l.owed - value + cost : null;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean) || !money.money) return;
    save.mutate(
      { money: money.money, amount: value ?? 0, date, interest: cost ?? 0, interest_id: interestId },
      {
        onSuccess() {
          onClose();
          notify(tr("Abono registrado"));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <MoneyFields
        money={money}
        label={borrowed ? tr("Pagaste desde") : tr("Te pagaron en")}
        currency={l.currency}
        kind={borrowed ? "expense" : "income"}
        error={shown(errors.money)}
        duplicated={isDuplicate(save.error)}
      />
      {!money.existing && (
        <div className="pair">
          <Field label={borrowed ? tr("Pagaste en total") : tr("Te pagaron en total")} error={shown(errors.amount)}>
            {(a) => <AmountInput {...a} currency={l.currency} value={amount} onChange={setAmount} placeholder="0" />}
          </Field>
          <PastDate label={tr("Fecha")} value={date} onChange={setDate} />
        </div>
      )}
      <InterestField loan={l} value={interest} onChange={setInterest} error={shown(errors.interest)} />
      {left !== null && left >= 0 && <p className="muted">{tr("Después faltarán {amount}.", { amount: format(left, l.currency) })}</p>}
      <SheetFoot error={save.error} pending={save.isPending} label={tr("Registrar abono")} />
    </form>
  );
}
