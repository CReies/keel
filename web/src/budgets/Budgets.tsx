import { useState } from "react";
import { useBudgets } from "../features/budgets/facades/budgets.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import type { BudgetMonth } from "../api/types/BudgetMonth";
import type { CurrencyBudget } from "../api/types/CurrencyBudget";
import { monthName, monthOffset, monthOnly, today } from "../shared/lib/dates.ts";
import { CURRENCY_NAME } from "../shared/lib/money.ts";
import { Progress } from "../shared/ui/elements/Progress.tsx";
import { navigate, useSearch } from "../shared/lib/route.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { BudgetSheet, type BudgetTarget } from "./BudgetSheet.tsx";
import { perDay, sortLines, type BudgetRow } from "./model.ts";

/** A year ahead is enough to prepare what is coming. */
const AHEAD = 12;

export function Budgets() {
  const asked = new URLSearchParams(useSearch()).get("mes");
  const current = monthOffset(today(), 0);
  const month = asked && /^20\d\d-(0[1-9]|1[0-2])$/.test(asked) ? `${asked}-01` : current;
  const q = useBudgets(month);
  const [target, setTarget] = useState<BudgetTarget>({});
  const [open, setOpen] = useState(false);
  const go = (n: number) => navigate(`/presupuestos?mes=${monthOffset(month, n).slice(0, 7)}`, { replace: true });
  const edit = (t: BudgetTarget) => {
    setTarget(t);
    setOpen(true);
  };
  const name = month.slice(0, 4) === current.slice(0, 4) ? monthOnly(month) : monthName(month);
  const empty = q.data?.currencies.length === 0;
  return (
    <>
      <header className="head">
        <h1>Presupuestos de {name}</h1>
        <div className="steps">
          <button type="button" className="button quiet" aria-label="Mes anterior" onClick={() => go(-1)}>
            Anterior
          </button>
          <button type="button" className="button quiet" aria-label="Mes siguiente" disabled={month >= monthOffset(current, AHEAD)} onClick={() => go(1)}>
            Siguiente
          </button>
        </div>
      </header>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <>
          {q.data.currencies.map((c) => (
            <Currency key={c.currency} budget={c} month={q.data} onEdit={(l) => edit({ line: l, currency: c.currency })} />
          ))}
          {empty && (
            <div className="empty">
              <p>Pon cuánto quieres gastar al mes en una categoría y mira cuánto te queda.</p>
            </div>
          )}
          <div className="actions">
            <button type="button" className={empty ? "button strong" : "button"} onClick={() => edit({})}>
              Agregar presupuesto
            </button>
          </div>
          <BudgetSheet target={target} month={month} budgets={q.data} open={open} onClose={() => setOpen(false)} />
        </>
      )}
    </>
  );
}

function Currency({ budget: b, month, onEdit }: { budget: CurrencyBudget; month: BudgetMonth; onEdit: (l: BudgetRow) => void }) {
  const { data: categories = [] } = useCategories();
  const left = b.limit - b.spent;
  const daily = perDay(left, month.days_left);
  return (
    <section className="invested" aria-label={`Presupuestos en ${CURRENCY_NAME[b.currency].toLowerCase()}`}>
      <BigFigure className="grand-total" value={Math.abs(left)} currency={b.currency} />
      <p>
        {left < 0 ? "Es lo que te pasaste. " : "Es lo que te queda. "}Has gastado <Amount value={b.spent} currency={b.currency} /> de <Amount value={b.limit} currency={b.currency} />.
        {daily > 0 && (
          <>
            {" "}
            Son <Amount value={daily} currency={b.currency} /> al día hasta fin de mes.
          </>
        )}
      </p>
      <ul className="budgets">
        {sortLines(b.lines, categories).map((l) => (
          <li key={l.category_id} className={l.inside ? "agenda-row inside" : "agenda-row"}>
            <div>
              <button type="button" className="link" aria-label={`Editar el presupuesto de ${l.name}`} onClick={() => onEdit(l)}>
                {l.name}
              </button>
            </div>
            <span>
              <Amount value={l.spent} currency={b.currency} /> <span className="muted">de <Amount value={l.limit} currency={b.currency} /></span>
            </span>
            <Progress value={l.spent} of={l.limit} over={l.spent > l.limit} />
            <p className={l.spent > l.limit ? "error wide" : "muted wide"}>
              {l.spent > l.limit ? "Te pasaste por " : "Quedan "}
              <Amount value={Math.abs(l.limit - l.spent)} currency={b.currency} />
            </p>
          </li>
        ))}
      </ul>
      {b.outside !== 0 && (
        <p className="line">
          <span>Gastado en lo que no tiene presupuesto</span>
          <Amount value={b.outside} currency={b.currency} />
        </p>
      )}
    </section>
  );
}
