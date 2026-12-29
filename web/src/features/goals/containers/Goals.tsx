import { useState } from "react";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useGoals } from "../facades/goals.ts";
import { goalPath } from "../model/goals.ts";
import { OpenGoals } from "../ui/OpenGoals.tsx";
import { GoalSheet } from "./GoalSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function Goals() {
  const q = useGoals();
  const [adding, setAdding] = useState(false);
  if (q.isPending) return <Loading title={tr("Objetivos")} />;
  if (q.isError) return <Failure title={tr("Objetivos")} error={q.error} onRetry={() => void q.refetch()} />;
  const { goals, closed } = q.data;
  return (
    <>
      <header className="head">
        <h1>{tr("Objetivos")}</h1>
        <button type="button" className={goals.length ? "button" : "button strong"} onClick={() => setAdding(true)}>
          {tr("Agregar objetivo")}
        </button>
      </header>
      {goals.length ? (
        <OpenGoals list={q.data} />
      ) : (
        <div className="empty">
          <p>{tr("Di para qué ahorras y qué parte de tus cuentas es para eso. El dinero no se mueve: Keel solo cuida que no lo cuentes dos veces.")}</p>
        </div>
      )}
      {closed.length > 0 && (
        <details className="archived">
          <summary>{tr("Terminados ({length})", { length: closed.length })}</summary>
          <ul>
            {closed.map((g) => (
              <li key={g.id}>
                <Link className="line" href={goalPath(g.id)}>
                  <span>
                    {g.name}
                    <span className="status muted">{rich("Terminó el {date}", { date: <Day date={g.closing!.date} /> })}</span>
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
