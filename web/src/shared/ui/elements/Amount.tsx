import { mainCurrency } from "../../lib/region.ts";
import type { Currency } from "../../../api/types/shared/Currency";
import { useAmountVisibility } from "../../lib/money/amounts.ts";
import { format } from "../../lib/money/money.ts";
import { tr } from "../../language/tr.ts";

export function Amount({ value, currency = mainCurrency(), signed = false }: { value: number; currency?: Currency; signed?: boolean }) {
  if (useAmountVisibility() === "hidden") {
    return (
      <span className="amount">
        <span aria-hidden="true">•••••</span>
        <span className="sr-only">{tr("Monto oculto")}</span>
      </span>
    );
  }
  return <span className="amount">{format(value, currency, signed)}</span>;
}
