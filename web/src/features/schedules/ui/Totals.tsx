import type { ScheduleGroup } from "../../../api/types/ScheduleGroup";
import type { ScheduleTotal } from "../../../api/types/ScheduleTotal";
import { pluralize } from "../../../shared/lib/money.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { rounded } from "../model/schedules.ts";

const OTHER: Record<Exclude<ScheduleGroup, "subscriptions">, string> = { payments: "Otros pagos", income: "Ingresos" };

/** What the schedules add up to in a month. */
export function Totals({ totals }: { totals: ScheduleTotal[] }) {
  if (!totals.length) return null;
  const subscriptions = totals.filter((t) => t.group === "subscriptions");
  const others = totals.filter((t) => t.group !== "subscriptions");
  return (
    <section aria-labelledby="t-totals">
      <h2 id="t-totals">{subscriptions.length ? "Suscripciones al mes" : "Al mes"}</h2>
      {subscriptions.map((t) => (
        <div key={t.currency}>
          <BigFigure className="second-total" value={rounded(t.monthly, t.currency)} currency={t.currency} />
          <p className="muted">
            {pluralize(t.count, "suscripción", "suscripciones")}, <Amount value={rounded(t.yearly, t.currency)} currency={t.currency} /> al año.
          </p>
        </div>
      ))}
      {others.length > 0 && (
        <ul className="breakdown">
          {others.map((t) => (
            <li key={t.group + t.currency}>
              <span>{OTHER[t.group as keyof typeof OTHER]}</span>
              <span>
                <Amount value={rounded(t.monthly, t.currency)} currency={t.currency} signed={t.group === "income"} /> <span className="muted">al mes</span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
