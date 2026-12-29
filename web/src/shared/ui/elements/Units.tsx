import { useAmountVisibility } from "../../lib/money/amounts.ts";
import { formatDecimal } from "../../lib/money/decimal.ts";
import { plural, tr } from "../../language/tr.ts";

/** With the price next to them they would tell the amount: they are hidden with it. */
export function Units({ count }: { count: string }) {
  const hidden = useAmountVisibility() === "hidden";
  return hidden ? tr("Unidades ocultas") : `${formatDecimal(count)} ${plural(Number(count), "unidad", "unidades")}`;
}
