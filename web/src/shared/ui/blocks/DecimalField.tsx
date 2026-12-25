import { AmountInput } from "./AmountInput.tsx";
import { Field } from "./Field.tsx";

export function DecimalField(p: { label: string; value: string; onChange: (v: string) => void; error?: string | undefined; help?: string | undefined }) {
  return (
    <Field label={p.label} error={p.error} help={p.help}>
      {(a) => <AmountInput {...a} value={p.value} onChange={p.onChange} places={8} placeholder="0" />}
    </Field>
  );
}
