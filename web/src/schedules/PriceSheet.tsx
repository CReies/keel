import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Schedule } from "../api/types/Schedule";
import type { ScheduleDetail } from "../api/types/ScheduleDetail";
import { today } from "../shared/lib/dates.ts";
import { CURRENCY_NAME, parseAmount, toInput } from "../shared/lib/money.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";

type Props = { schedule: Schedule; open: boolean; onClose: () => void };

export function PriceSheet(p: Props) {
  return (
    <Sheet title="Cambiar el monto" open={p.open} onClose={p.onClose}>
      <EditForm {...p} />
    </Sheet>
  );
}

function EditForm({ schedule: s, onClose }: Props) {
  const [amount, setAmount] = useState(toInput(s.amount));
  const [from, setFrom] = useState(s.pending[0]?.date ?? s.next?.date ?? today());
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: { amount: number; from: string }) => request<ScheduleDetail>("PUT", `/schedules/${s.id}/price`, { ...d, version: s.version }));
  const value = parseAmount(amount);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!value) return;
    save.mutate(
      { amount: value, from },
      {
        onSuccess() {
          onClose();
          notify("Monto cambiado");
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field className="large" label={`Nuevo monto en ${CURRENCY_NAME[s.currency].toLowerCase()}`} error={submitted && !value ? "Escribe el monto." : undefined}>
        {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <Field label="Desde" help="Lo que ya está registrado no cambia.">
        {(a) => <input {...a} type="date" max="2100-12-31" value={from} onChange={(e) => e.target.value && setFrom(e.target.value)} />}
      </Field>
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Cambiar monto"}
        </button>
      </footer>
    </form>
  );
}
