import type { Currency } from "../../../api/types/shared/Currency";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import type { Terms, TermErrors } from "../model/loans.ts";
import { tr } from "../../../shared/language/tr.ts";

export const TermFields = ({ currency, terms, onChange, errors, help }: { currency: Currency; terms: Terms; onChange: (t: Terms) => void; errors: TermErrors; help?: string | undefined }) => (
  <>
    <Field label={tr("Cuota de cada mes (opcional)")} error={errors.installment} help={help ?? tr("Con ella Keel dice cuántas cuotas faltan.")}>
      {(a) => <AmountInput {...a} currency={currency} value={terms.installment} onChange={(installment) => onChange({ ...terms, installment })} placeholder="0" />}
    </Field>
    <div className="pair">
      <Field label={tr("Tasa E.A. % (opcional)")} error={errors.annual}>
        {(a) => <input {...a} value={terms.annual} inputMode="decimal" autoComplete="off" onChange={(e) => onChange({ ...terms, annual: e.target.value })} />}
      </Field>
      <Field label={tr("Se termina de pagar (opcional)")}>
        {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={terms.due} onChange={(e) => onChange({ ...terms, due: e.target.value })} />}
      </Field>
    </div>
  </>
);
