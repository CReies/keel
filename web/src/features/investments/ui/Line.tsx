import type { Currency } from "../../../api/types/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";

/** A line of what something gives. */
export function Line({ name, value, currency, strong = false, signed = false }: { name: string; value: number; currency: Currency; strong?: boolean; signed?: boolean }) {
  const amount = <Amount value={value} currency={currency} signed={signed} />;
  return (
    <li>
      <span>{name}</span>
      {strong ? <strong>{amount}</strong> : amount}
    </li>
  );
}
