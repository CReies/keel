import type { Goal } from "../../../api/types/goals/Goal";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { stageName } from "../model/goals.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** Each stop up to the target, and which ones are already there. */
export function Stages({ goal: g }: { goal: Goal }) {
  const last = { months: g.months, amount: g.target, reached: g.missing === 0 };
  function label(m: Goal["milestones"][number]) {
    if (m.months) return stageName(m, g.currency);
    return m === last ? tr("Meta") : <Amount value={m.amount} currency={g.currency} />;
  }
  return (
    <section className="holding" aria-labelledby="t-stages">
      <h2 id="t-stages">{tr("Etapas")}</h2>
      <ol className="breakdown">
        {[...g.milestones, last].map((m) => (
          <li key={m.amount}>
            <span>
              {label(m)}
              {m.reached ? (
                <span className="status matches">{tr("Lista")}</span>
              ) : (
                <span className="status muted">
                  {rich("Faltan {amount}", { amount: <Amount value={m.amount - g.saved} currency={g.currency} /> })}
                </span>
              )}
            </span>
            {(m.months || m === last) && <Amount value={m.amount} currency={g.currency} />}
          </li>
        ))}
      </ol>
    </section>
  );
}
