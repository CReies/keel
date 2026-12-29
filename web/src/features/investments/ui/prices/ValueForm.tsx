import { useState, type FormEvent } from "react";
import { today } from "../../../../shared/lib/dates.ts";
import { parseDecimal } from "../../../../shared/lib/money/decimal.ts";
import { DecimalField } from "../../../../shared/ui/blocks/DecimalField.tsx";
import { PastDate } from "../../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { label: string; help: string | undefined; pending: boolean; error: unknown; onSubmit: (date: string, value: string) => void };

export function ValueForm({ label, help, pending, error, onSubmit }: Props) {
  const [date, setDate] = useState(today());
  const [text, setText] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const value = parseDecimal(text);
  const valid = value && value !== "0";
  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (valid) onSubmit(date, value);
  }
  return (
    <form className="form" onSubmit={submit} noValidate>
      <DecimalField label={label} value={text} onChange={setText} error={submitted && !valid ? tr("Escribe un valor mayor que cero.") : undefined} help={help} />
      <PastDate label={tr("Fecha")} value={date} onChange={setDate} />
      <SheetFoot error={error} pending={pending} label={tr("Guardar")} />
    </form>
  );
}
