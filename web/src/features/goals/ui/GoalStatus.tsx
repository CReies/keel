import type { Goal } from "../../../api/types/Goal";
import { monthName } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { isDone, lastsText, nextStage, stageName } from "../model/goals.ts";

/** What is left, by when and what does not add up. */
export function GoalStatus({ goal: g }: { goal: Goal }) {
  const lasts = g.covers === null ? null : lastsText(g.covers);
  const next = nextStage(g);
  return (
    <>
      {lasts && <p className="lasts">Te alcanza para {lasts} de gastos.</p>}
      {next && (
        <p>
          Próxima etapa, {stageName(next, g.currency)}: faltan <Amount value={next.amount - g.saved} currency={g.currency} />.
        </p>
      )}
      <p className="muted">
        {isDone(g) ? (
          <>
            Completo: la meta es <Amount value={g.target} currency={g.currency} />.
          </>
        ) : (
          <>
            Faltan <Amount value={g.missing} currency={g.currency} /> de <Amount value={g.target} currency={g.currency} />.
          </>
        )}
        {!isDone(g) && g.deadline && g.monthly !== null && (
          <>
            {" "}
            Ahorra <Amount value={g.monthly} currency={g.currency} /> al mes para llegar en <Day date={g.deadline}>{monthName(g.deadline)}</Day>.
          </>
        )}
      </p>
      {g.short > 0 && (
        <p className="error">
          Sus cuentas ya no tienen <Amount value={g.short} currency={g.currency} /> de lo que le asignaste.
        </p>
      )}
    </>
  );
}
