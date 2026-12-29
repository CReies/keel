import { format, parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { useState, type FormEvent } from "react";
import type { Loan } from "../../../api/types/loans/Loan";
import { formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useChangeLoan } from "../facades/loans.ts";
import { termErrors } from "../model/loans.ts";
import { TermFields } from "../ui/TermFields.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { loan: Loan; onClose: () => void };

export function EditLoanSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Editar préstamo")} open={open} onClose={p.onClose}>
      <EditLoanForm {...p} />
    </Sheet>
  );
}

function EditLoanForm({ loan: l, onClose }: Props) {
  const [name, setName] = useState(l.name);
  const [terms, setTerms] = useState({ annual: l.annual ? formatDecimal(l.annual) : "", due: l.due ?? "", installment: l.installment && !l.installment_guessed ? toInput(l.installment) : "" });
  const [submitted, setSubmitted] = useState(false);
  const save = useChangeLoan(l.id);
  const nameError = name.trim() ? undefined : tr("Escribe un nombre.");
  const errors = termErrors(terms);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError || errors.annual || errors.installment) return;
    save.mutate(
      { version: l.version, name: name.trim(), annual: terms.annual.trim() || null, due: terms.due || null, installment: parseAmount(terms.installment) ?? 0, archived: l.archived },
      {
        onSuccess() {
          onClose();
          notify(tr("Préstamo guardado"));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={tr("Nombre")} error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <TermFields
        currency={l.currency}
        terms={terms}
        onChange={setTerms}
        errors={submitted ? errors : {}}
        help={l.installment && l.installment_guessed ? tr("Según tus abonos es de {amount}.", { amount: format(l.installment, l.currency) }) : undefined}
      />
      <SheetFoot error={save.error} pending={save.isPending} label={tr("Guardar préstamo")} />
    </form>
  );
}
