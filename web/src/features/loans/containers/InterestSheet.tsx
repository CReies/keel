import { useState, type FormEvent } from "react";
import type { Loan } from "../../../api/types/loans/Loan";
import type { LoanMovement } from "../../../api/types/loans/LoanMovement";
import { newId } from "../../../shared/lib/id.ts";
import { format, parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useSetInterest } from "../facades/loans.ts";
import { InterestField } from "../ui/InterestField.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { loan: Loan; movement: LoanMovement; onClose: () => void };

/** Says how much of a payment already recorded was interest. */
export function InterestSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Intereses del abono")} open={open} onClose={p.onClose}>
      <InterestForm {...p} />
    </Sheet>
  );
}

function InterestForm({ loan: l, movement: m, onClose }: Props) {
  const [id] = useState(newId);
  const [text, setText] = useState(m.interest ? toInput(m.interest) : "");
  const value = text ? parseAmount(text) : 0;
  const save = useSetInterest(l.id, m.transaction_id);

  function submit(e: FormEvent) {
    e.preventDefault();
    if (value === null) return;
    save.mutate(
      { interest: value, interest_id: id },
      {
        onSuccess() {
          onClose();
          notify(tr("Intereses guardados"));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <p className="muted">{tr("El abono fue de {amount}.", { amount: format(m.amount, l.currency) })}</p>
      <InterestField loan={{ ...l, suggested_interest: null }} value={text} onChange={setText} error={value === null ? tr("Ese monto no se puede leer.") : undefined} />
      <SheetFoot error={save.error} pending={save.isPending} label={tr("Guardar intereses")} />
    </form>
  );
}
