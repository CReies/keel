import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalList } from "../../../api/types/goals/GoalList";
import { currencyName } from "../../../shared/lib/money/currencies.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { goalPath } from "../model/goals.ts";
import { GoalStatus } from "./GoalStatus.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** What is saved in each currency, for what, and what is still free. */
export function OpenGoals({ list }: { list: GoalList }) {
  const used = list.totals.filter((t) => list.goals.some((g) => g.currency === t.currency));
  return (
    <>
      {used.map((t) => (
        <section key={t.currency} className="invested" aria-label={tr("Ahorrado en {currency}", { currency: currencyName(t.currency) })}>
          <BigFigure className="grand-total" value={t.assigned} currency={t.currency} />
          <p>
            {rich("Ahorrado para tus objetivos. Tienes {amount} sin objetivo.", { amount: <Amount value={t.free} currency={t.currency} /> })}
          </p>
        </section>
      ))}
      <div className="reconciliation card-detail">
        <ul aria-label={tr("Objetivos abiertos")}>
          {list.goals.map((g) => (
            <GoalRow key={g.id} goal={g} />
          ))}
        </ul>
        <section aria-labelledby="t-free">
          <h2 id="t-free">{tr("Sin objetivo")}</h2>
          <dl className="breakdown">
            {list.accounts
              .filter((a) => used.some((t) => t.currency === a.currency))
              .map((a) => (
                <Pair key={a.account_id} name={a.name}>
                  <Amount value={a.free} currency={a.currency} />
                </Pair>
              ))}
          </dl>
        </section>
      </div>
    </>
  );
}

function GoalRow({ goal: g }: { goal: Goal }) {
  return (
    <li className="agenda-row">
      <div>
        <Link href={goalPath(g.id)}>{g.name}</Link>
      </div>
      <Amount value={g.saved} currency={g.currency} />
      <Progress value={g.saved} of={g.target} marks={g.milestones.map((m) => m.amount)} />
      <div className="wide">
        <GoalStatus goal={g} />
      </div>
    </li>
  );
}
