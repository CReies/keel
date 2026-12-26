import type { Currency } from "../../../api/types/Currency";
import { CURRENCY_NAME } from "../../lib/money.ts";
import { Field } from "./Field.tsx";

/** With a single currency there is nothing to choose. */
export function CurrencyField({ value, currencies, onChange }: { value: Currency; currencies: Currency[]; onChange: (c: Currency) => void }) {
  if (currencies.length < 2) return null;
  return (
    <Field label="Moneda">
      {(a) => (
        <select {...a} value={value} onChange={(e) => onChange(e.target.value as Currency)}>
          {currencies.map((c) => (
            <option key={c} value={c}>
              {CURRENCY_NAME[c]}
            </option>
          ))}
        </select>
      )}
    </Field>
  );
}
