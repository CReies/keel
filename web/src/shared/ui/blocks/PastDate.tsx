import { today } from "../../lib/dates.ts";
import { Field } from "./Field.tsx";

/** A day that already happened. */
export function PastDate({ label, value, onChange, help }: { label: string; value: string; onChange: (v: string) => void; help?: string | undefined }) {
  return (
    <Field label={label} help={help}>
      {(a) => <input {...a} type="date" min="1990-01-01" max={today()} value={value} onChange={(e) => e.target.value && onChange(e.target.value)} />}
    </Field>
  );
}
