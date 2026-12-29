import type { Loan } from "../../../api/types/loans/Loan";
import { format, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** How much of a payment was interest. The one of the rate can be used. */
export function InterestField({ loan: l, value, onChange, error }: { loan: Loan; value: string; onChange: (v: string) => void; error: string | undefined }) {
  const suggested = l.suggested_interest;
  return (
    <>
      <Field
        label={tr("De eso, intereses")}
        error={error}
        help={l.direction === "borrowed" ? tr("Solo esta parte cuenta como gasto. El resto baja la deuda.") : tr("Solo esta parte cuenta como ingreso. El resto baja lo que te deben.")}
      >
        {(a) => <AmountInput {...a} currency={l.currency} value={value} onChange={onChange} placeholder="0" />}
      </Field>
      {Boolean(suggested) && !value && (
        <button type="button" className="button wrap" onClick={() => onChange(toInput(suggested!))}>
          {tr("Usar {amount}, según la tasa", { amount: format(suggested!, l.currency) })}
        </button>
      )}
    </>
  );
}
