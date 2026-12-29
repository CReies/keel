import type { CSSProperties } from "react";
import type { CardSummary } from "../../../api/types/cards/CardSummary";
import type { Currency } from "../../../api/types/shared/Currency";
import { useAmountVisibility } from "../../../shared/lib/money/amounts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { LOW, percentLeft } from "../model/cards.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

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
        {rich("Cupo {amount}", { amount: <Amount value={limit} currency={currency} /> })}
      </span>
      {limit > 0 && left < LOW ? (
        <span className="error">{tr("Queda el {left}\u00a0%", { left })}</span>
      ) : (
        <span>
          {rich("Usado {amount}", { amount: <Amount value={limit - available} currency={currency} /> })}
        </span>
      )}
    </p>
  );
}
