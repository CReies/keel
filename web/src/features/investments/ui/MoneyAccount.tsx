import type { Account } from "../../../api/types/accounts/Account";
import { Field } from "../../../shared/ui/blocks/Field.tsx";

type Props = { label: string; stays: string; options: Account[]; value: string; onChange: (v: string) => void };

/** Which account the money leaves from or arrives at. Empty: it is in the investment account. */
export const MoneyAccount = ({ label, stays, options, value, onChange }: Props) => (
  <Field label={label}>
    {(a) => (
      <select {...a} value={value} onChange={(e) => onChange(e.target.value)}>
        {options.map((o) => (
          <option key={o.id} value={o.id}>
            {o.name}
          </option>
        ))}
        <option value="">{stays}</option>
      </select>
    )}
  </Field>
);
