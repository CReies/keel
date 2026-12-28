import { useAmountVisibility } from "../../lib/amounts.ts";
import { formatDecimal } from "../../lib/decimal.ts";

/** With the price next to them they would tell the amount: they are hidden with it. */
export function Units({ count }: { count: string }) {
  const hidden = useAmountVisibility() === "hidden";
  return hidden ? "Unidades ocultas" : `${formatDecimal(count)} ${count === "1" ? "unidad" : "unidades"}`;
}
