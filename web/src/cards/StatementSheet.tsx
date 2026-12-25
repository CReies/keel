import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Bill } from "../api/types/Bill";
import type { CardView } from "../api/types/CardView";
import type { RealStatement } from "../api/types/RealStatement";
import type { StatementInput } from "../api/types/StatementInput";
import { today } from "../shared/lib/dates.ts";
import { parseAmount, toInput } from "../shared/lib/money.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";

type Props = { id: string; bill: Bill; real: RealStatement | null; open: boolean; onClose: () => void };

/** What the bank charged in a cutoff, typed by hand. It rules over what Keel calculates. */
export function StatementSheet(p: Props) {
  return (
    <Sheet title="Valores del extracto" open={p.open} onClose={p.onClose}>
      <EditForm {...p} />
    </Sheet>
  );
}

function EditForm({ id, bill, real, onClose }: Props) {
  const [cutoff, setCutoff] = useState(bill.cutoff);
  const [due, setDue] = useState(real?.due ?? bill.due);
  const [minimum, setMinimum] = useState(real ? toInput(real.minimum) : "");
  const [total, setTotal] = useState(real ? toInput(real.total) : "");
  const [interest, setInterest] = useState(real ? toInput(real.interest) : "");
  const [late, setLate] = useState(real?.late_interest ? toInput(real.late_interest) : "");
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: StatementInput) => request<CardView>("PUT", `/cards/${id}/statements/${cutoff}`, d));
  const wrong = (text: string) => (submitted && parseAmount(text) === null ? "Escribe el monto." : undefined);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    const [m, t] = [parseAmount(minimum), parseAmount(total)];
    if (m === null || t === null) return;
    save.mutate(
      { due, minimum: m, total: t, interest: parseAmount(interest) ?? 0, late_interest: parseAmount(late) ?? 0 },
      {
        onSuccess() {
          onClose();
          notify("Valores del extracto guardados");
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <div className="pair">
        <Field label="Fecha de corte">
          {(a) => <input {...a} type="date" max={today()} disabled={Boolean(real)} value={cutoff} onChange={(e) => e.target.value && setCutoff(e.target.value)} />}
        </Field>
        <Field label="Fecha límite de pago">
          {(a) => <input {...a} type="date" value={due} onChange={(e) => e.target.value && setDue(e.target.value)} />}
        </Field>
      </div>
      <Field label="Pago mínimo" error={wrong(minimum)}>
        {(a) => <AmountInput {...a} value={minimum} onChange={setMinimum} placeholder="0" />}
      </Field>
      <Field label="Pago total" help="Con signo menos si es saldo a favor." error={wrong(total)}>
        {(a) => <AmountInput {...a} value={total} onChange={setTotal} signed placeholder="0" />}
      </Field>
      <div className="pair">
        <Field label="Intereses corrientes">
          {(a) => <AmountInput {...a} value={interest} onChange={setInterest} placeholder="0" />}
        </Field>
        <Field label="Intereses de mora">
          {(a) => <AmountInput {...a} value={late} onChange={setLate} placeholder="0" />}
        </Field>
      </div>
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Guardar valores"}
        </button>
      </footer>
    </form>
  );
}
