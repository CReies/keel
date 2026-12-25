import { useState, type FormEvent } from "react";
import type { Loan } from "../../../api/types/Loan";
import { formatDecimal } from "../../../shared/lib/decimal.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useChangeLoan } from "../facades/loans.ts";
import { rateError } from "../model/loans.ts";
import { TermFields } from "../ui/TermFields.tsx";

type Props = { loan: Loan; onClose: () => void };

export function EditLoanSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title="Editar préstamo" open={open} onClose={p.onClose}>
      <EditLoanForm {...p} />
    </Sheet>
  );
}

function EditLoanForm({ loan: l, onClose }: Props) {
  const [name, setName] = useState(l.name);
  const [terms, setTerms] = useState({ annual: l.annual ? formatDecimal(l.annual) : "", due: l.due ?? "" });
  const [submitted, setSubmitted] = useState(false);
  const save = useChangeLoan(l.id);
  const nameError = name.trim() ? undefined : "Escribe un nombre.";
  const annualError = rateError(terms.annual);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError || annualError) return;
    save.mutate(
      { version: l.version, name: name.trim(), annual: terms.annual.trim() || null, due: terms.due || null, archived: l.archived },
      {
        onSuccess() {
          onClose();
          notify("Préstamo guardado");
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label="Nombre" error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <TermFields terms={terms} onChange={setTerms} error={submitted ? annualError : undefined} />
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar préstamo" />
    </form>
  );
}
