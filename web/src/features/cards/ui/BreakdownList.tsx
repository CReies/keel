import type { Breakdown } from "../../../api/types/Breakdown";
import type { Currency } from "../../../api/types/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { breakdownLines } from "../model/cards.ts";

export function BreakdownList({ breakdown, currency }: { breakdown: Breakdown; currency: Currency }) {
  const lines = breakdownLines(breakdown);
  if (!lines.length) return null;
  return (
    <ul className="breakdown">
      {lines.map((l) => (
        <li key={l.name}>
          <span>{l.name}</span>
          <Amount value={l.amount} currency={currency} />
        </li>
      ))}
    </ul>
  );
}
