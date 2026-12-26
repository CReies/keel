import { useState } from "react";
import { useGoals } from "../api/queries.ts";
import type { Goal } from "../api/types/Goal";
import type { GoalList } from "../api/types/GoalList";
import { monthName, shortDate } from "../shared/lib/dates.ts";
import { Progress } from "../shared/ui/elements/Progress.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { GoalSheet } from "./GoalSheets.tsx";
import { goalPath, isDone, lastsText, nextStage, stageName } from "./model.ts";

export function Goals() {
  const q = useGoals();
  const [adding, setAdding] = useState(false);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const { goals, closed } = q.data;
  return (
    <>
      <header className="head">
        <h1>Objetivos</h1>
        <button type="button" className={goals.length ? "button" : "button strong"} onClick={() => setAdding(true)}>
          Agregar objetivo
        </button>
      </header>
      {goals.length ? (
        <Open list={q.data} />
      ) : (
        <div className="empty">
          <p>Di para qué ahorras y qué parte de tus cuentas es para eso. El dinero no se mueve: Keel solo cuida que no lo cuentes dos veces.</p>
        </div>
      )}
      {closed.length > 0 && (
        <details className="archived">
          <summary>Terminados ({closed.length})</summary>
          <ul>
            {closed.map((g) => (
              <li key={g.id}>
                <Link className="line" href={goalPath(g.id)}>
                  <span>
                    {g.name}
                    <span className="status muted">Terminó el {shortDate(g.closing!.date)}</span>
                  </span>
                  <Amount value={g.closing!.amount} currency={g.currency} />
                </Link>
              </li>
            ))}
          </ul>
        </details>
      )}
      <GoalSheet open={adding} onClose={() => setAdding(false)} />
    </>
  );
}

function Open({ list }: { list: GoalList }) {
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
      <Progress value={g.saved} of={g.target} marks={g.milestones.map((m) => m.amount)} />
      <div className="wide">
        <GoalStatus goal={g} />
      </div>
    </li>
  );
}

/** How long it lasts, what is left, by when and what does not add up. */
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
            Ahorra <Amount value={g.monthly} currency={g.currency} /> al mes para llegar en {monthName(g.deadline)}.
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
