import type { CSSProperties } from "react";
import type { Breakdown } from "../api/types/Breakdown";
import type { CardSummary } from "../api/types/CardSummary";
import type { Currency } from "../api/types/Currency";
import { useAmountVisibility } from "../shared/lib/amounts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { LOW, breakdownLines, percentLeft } from "./model.ts";

/** One segment per card, as wide as its limit. The dark part is what is left. */
export function LimitBar({ cards, thin = false }: { cards: CardSummary[]; thin?: boolean }) {
  const hidden = useAmountVisibility() === "hidden";
  const known = cards.filter((c) => c.status && c.status.credit_limit > 0);
  if (!known.length) return null;
  return (
    <div className={`limit-bar ${thin ? "thin" : ""}`} aria-hidden="true">
      {known.map(({ account_id, status }) => (
        <span key={account_id} style={{ flexGrow: status!.credit_limit }}>
          <i style={{ "--part": hidden ? "0%" : `${percentLeft(status!.available, status!.credit_limit)}%` } as CSSProperties} />
        </span>
      ))}
    </div>
  );
}

export function LimitFoot({ limit, available, currency }: { limit: number; available: number; currency: Currency }) {
  const left = percentLeft(available, limit);
  return (
    <p className="limit-foot muted">
      <span>
        Cupo <Amount value={limit} currency={currency} />
      </span>
      {limit > 0 && left < LOW ? (
        <span className="error">Queda el {left}&nbsp;%</span>
      ) : (
        <span>
          Usado <Amount value={limit - available} currency={currency} />
        </span>
      )}
    </p>
  );
}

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
