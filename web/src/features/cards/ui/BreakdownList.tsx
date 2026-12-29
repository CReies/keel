import type { Breakdown } from "../../../api/types/cards/Breakdown";
import type { Currency } from "../../../api/types/shared/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { breakdownLines } from "../model/cards.ts";

export function BreakdownList({ breakdown, currency }: { breakdown: Breakdown; currency: Currency }) {
  const lines = breakdownLines(breakdown);
  if (!lines.length) return null;
  return (
    <dl className="breakdown">
      {lines.map((l) => (
        <Pair key={l.name} name={l.name}>
          <Amount value={l.amount} currency={currency} />
        </Pair>
      ))}
    </dl>
  );
}
