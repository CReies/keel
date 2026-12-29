import type { ScheduleGroup } from "../../../api/types/schedules/ScheduleGroup";
import type { ScheduleTotal } from "../../../api/types/schedules/ScheduleTotal";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { rounded } from "../model/schedules.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

const OTHER: Record<Exclude<ScheduleGroup, "subscriptions">, string> = { payments: tr("Otros pagos"), income: tr("Ingresos") };

/** What the schedules add up to in a month. */
export function Totals({ totals }: { totals: ScheduleTotal[] }) {
  if (!totals.length) return null;
  const subscriptions = totals.filter((t) => t.group === "subscriptions");
  const others = totals.filter((t) => t.group !== "subscriptions");
  return (
    <section aria-labelledby="t-totals">
      <h2 id="t-totals">{subscriptions.length ? tr("Suscripciones al mes") : tr("Al mes")}</h2>
      {subscriptions.map((t) => (
        <div key={t.currency}>
          <BigFigure className="second-total" value={rounded(t.monthly, t.currency)} currency={t.currency} />
          <p className="muted">
            {rich("{count}, {amount} al año.", { count: pluralize(t.count, "suscripción", "suscripciones"), amount: <Amount value={rounded(t.yearly, t.currency)} currency={t.currency} /> })}
          </p>
        </div>
      ))}
      {others.length > 0 && (
        <dl className="breakdown">
          {others.map((t) => (
            <Pair key={t.group + t.currency} name={OTHER[t.group as keyof typeof OTHER]}>
              <Amount value={rounded(t.monthly, t.currency)} currency={t.currency} signed={t.group === "income"} /> <span className="muted">{tr("al mes")}</span>
            </Pair>
          ))}
        </dl>
      )}
    </section>
  );
}
