import type { Goal } from "../../../api/types/goals/Goal";
import { monthName } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { isDone, lastsText, nextStage, stageName } from "../model/goals.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** What is left, by when and what does not add up. */
export function GoalStatus({ goal: g }: { goal: Goal }) {
  const lasts = g.covers === null ? null : lastsText(g.covers);
  const next = nextStage(g);
  return (
    <>
      {lasts && <p className="lasts">{tr("Te alcanza para {lasts} de gastos.", { lasts })}</p>}
      {next && (
        <p>
          {rich("Próxima etapa, {stageName}: faltan {amount}.", { stageName: stageName(next, g.currency), amount: <Amount value={next.amount - g.saved} currency={g.currency} /> })}
        </p>
      )}
      <p className="muted">
        {isDone(g) ? (
          <>
            {rich("Completo: la meta es {amount}.", { amount: <Amount value={g.target} currency={g.currency} /> })}
          </>
        ) : (
          <>
            {rich("Faltan {amount} de {amount2}.", { amount: <Amount value={g.missing} currency={g.currency} />, amount2: <Amount value={g.target} currency={g.currency} /> })}
          </>
        )}
        {!isDone(g) && g.deadline && g.monthly !== null && (
          <>
            {" "}{rich("Ahorra {amount} al mes para llegar en {date}.", { amount: <Amount value={g.monthly} currency={g.currency} />, date: <Day date={g.deadline}>{monthName(g.deadline)}</Day> })}
          </>
        )}
      </p>
      {g.short > 0 && (
        <p className="error">
          {rich("Sus cuentas ya no tienen {amount} de lo que le asignaste.", { amount: <Amount value={g.short} currency={g.currency} /> })}
        </p>
      )}
    </>
  );
}
