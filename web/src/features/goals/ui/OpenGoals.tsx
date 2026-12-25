import type { Goal } from "../../../api/types/Goal";
import type { GoalList } from "../../../api/types/GoalList";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { goalPath } from "../model/goals.ts";
import { GoalStatus } from "./GoalStatus.tsx";

/** What is saved in each currency, for what, and what is still free. */
export function OpenGoals({ list }: { list: GoalList }) {
  const used = list.totals.filter((t) => list.goals.some((g) => g.currency === t.currency));
  return (
    <>
      {used.map((t) => (
        <div key={t.currency} className="invested">
          <BigFigure className="grand-total" value={t.assigned} currency={t.currency} />
          <p>
            Ahorrado para tus objetivos. Tienes <Amount value={t.free} currency={t.currency} /> sin objetivo.
          </p>
        </div>
      ))}
      <div className="reconciliation card-detail">
        <ul aria-label="Objetivos abiertos">
          {list.goals.map((g) => (
            <GoalRow key={g.id} goal={g} />
          ))}
        </ul>
        <section aria-labelledby="t-free">
          <h2 id="t-free">Sin objetivo</h2>
          <ul className="breakdown">
            {list.accounts
              .filter((a) => used.some((t) => t.currency === a.currency))
              .map((a) => (
                <li key={a.account_id}>
                  <span>{a.name}</span>
                  <Amount value={a.free} currency={a.currency} />
                </li>
              ))}
          </ul>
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
      <Progress value={g.saved} of={g.target} />
      <div className="wide">
        <GoalStatus goal={g} />
      </div>
    </li>
  );
}
