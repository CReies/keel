import type { Account } from "../../../../api/types/accounts/Account";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";

type Props = { label: string; value: string | undefined; accounts: Account[]; disabled?: boolean; error?: string | undefined; onChange: (id: string) => void };

export const AccountSelect = ({ label, value, accounts, disabled, error, onChange }: Props) => (
  <Field label={label} error={error}>
    {(a) => (
      <select {...a} value={value} disabled={disabled} onChange={(e) => onChange(e.target.value)}>
        {accounts.map((x) => (
          <option key={x.id} value={x.id}>
            {x.name}
          </option>
        ))}
      </select>
    )}
  </Field>
);
