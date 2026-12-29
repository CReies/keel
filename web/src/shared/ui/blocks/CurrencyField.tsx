import type { Currency } from "../../../api/types/shared/Currency";
import { currencyTitle } from "../../lib/money/currencies.ts";
import { Field } from "./Field.tsx";
import { tr } from "../../language/tr.ts";

/** With a single currency there is nothing to choose. */
export function CurrencyField({ value, currencies, onChange }: { value: Currency; currencies: Currency[]; onChange: (c: Currency) => void }) {
  if (currencies.length < 2) return null;
  return (
    <Field label={tr("Moneda")}>
      {(a) => (
        <select {...a} value={value} onChange={(e) => onChange(e.target.value as Currency)}>
          {currencies.map((c) => (
            <option key={c} value={c}>
              {currencyTitle(c)}
            </option>
          ))}
        </select>
      )}
    </Field>
  );
}
