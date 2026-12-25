import { useGoals } from "../features/goals/facades/goals.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";

/** In the dashboard: what is saved for something, and the way in. */
export function GoalsLine() {
  const { data } = useGoals();
  const totals = data?.goals.length ? data.totals.filter((t) => t.assigned > 0) : [];
  return (
    <div className="in-pesos">
      {(totals.length ? totals : [undefined]).map((t) => (
        <p key={t?.currency ?? ""} className="line">
          <Link href="/objetivos">{t && t.currency !== "COP" ? "Ahorrado para objetivos, aparte" : t ? "Ahorrado para objetivos" : "Objetivos de ahorro"}</Link>
          {t && <Amount value={t.assigned} currency={t.currency} />}
        </p>
      ))}
    </div>
  );
}
