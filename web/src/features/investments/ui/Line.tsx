import type { ReactNode } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";

/** A line of what something gives. */
export function Line({ name, value, currency, strong = false, signed = false }: { name: ReactNode; value: number; currency: Currency; strong?: boolean; signed?: boolean }) {
  const amount = <Amount value={value} currency={currency} signed={signed} />;
  return (
    <Pair name={name}>{strong ? <strong>{amount}</strong> : amount}</Pair>
  );
}
