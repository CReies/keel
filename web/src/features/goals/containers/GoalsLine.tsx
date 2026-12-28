import type { GoalTotal } from "../../../api/types/GoalTotal";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useGoals } from "../facades/goals.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";

/** In the dashboard: what is saved for something, and the way in. */
export function GoalsLine() {
  const { data } = useGoals();
  const totals = data?.goals.length ? data.totals.filter((t) => t.assigned > 0) : [];
  return (
    <div className="in-pesos">
      {(totals.length ? totals : [undefined]).map((t) => (
        <p key={t?.currency ?? ""} className="line">
          <Link href="/objetivos">{titleOf(t)}</Link>
          {t && <Amount value={t.assigned} currency={t.currency} />}
        </p>
      ))}
    </div>
  );
}

function titleOf(t: GoalTotal | undefined) {
  if (!t) return "Objetivos de ahorro";
  return t.currency === mainCurrency() ? "Ahorrado para objetivos" : "Ahorrado para objetivos, aparte";
}
