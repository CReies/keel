import { useState } from "react";
import { monthName, monthOffset, monthOnly, today } from "../../../shared/lib/dates.ts";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { useCategories } from "../../categories/facades/categories.ts";
import { useBudgets } from "../facades/budgets.ts";
import type { BudgetTarget } from "../ui/BudgetForm.tsx";
import { CurrencyBudgets } from "../ui/CurrencyBudgets.tsx";
import { BudgetSheet } from "./BudgetSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** A year ahead is enough to prepare what is coming. */
const AHEAD = 12;

/** The month of the address, or the current one. */
function useMonth() {
  const asked = new URLSearchParams(useSearch()).get("mes");
  const current = monthOffset(today(), 0);
  const month = asked && /^20\d\d-(0[1-9]|1[0-2])$/.test(asked) ? `${asked}-01` : current;
  return { month, current };
}

export function Budgets() {
  const { month, current } = useMonth();
  const go = (n: number) => navigate(`/presupuestos?mes=${monthOffset(month, n).slice(0, 7)}`, { replace: true });
  const name = month.slice(0, 4) === current.slice(0, 4) ? monthOnly(month) : monthName(month);
  return (
    <>
      <header className="head">
        <h1>{tr("Presupuestos de {name}", { name })}</h1>
        <div className="steps">
          <button type="button" className="button quiet" aria-label={tr("Mes anterior")} onClick={() => go(-1)}>
            {tr("Anterior")}
          </button>
          <button type="button" className="button quiet" aria-label={tr("Mes siguiente")} disabled={month >= monthOffset(current, AHEAD)} onClick={() => go(1)}>
            {tr("Siguiente")}
          </button>
        </div>
      </header>
      <Month month={month} />
    </>
  );
}

function Month({ month }: { month: string }) {
  const q = useBudgets(month);
  const { data: categories = [] } = useCategories();
  const [target, setTarget] = useState<BudgetTarget>({});
  const [open, setOpen] = useState(false);
  const edit = (t: BudgetTarget) => {
    setTarget(t);
    setOpen(true);
  };
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const { currencies, days_left, averages } = q.data;
  return (
    <>
      {currencies.map((c) => (
        <CurrencyBudgets key={c.currency} budget={c} daysLeft={days_left} categories={categories} onEdit={(line) => edit({ line, currency: c.currency })} />
      ))}
      {!currencies.length && (
        <div className="empty">
          <p>{tr("Pon cuánto quieres gastar al mes en una categoría y mira cuánto te queda.")}</p>
        </div>
      )}
      <div className="actions">
        <button type="button" className={currencies.length ? "button" : "button strong"} onClick={() => edit({})}>
          {tr("Agregar presupuesto")}
        </button>
      </div>
      <BudgetSheet target={target} month={month} averages={averages} open={open} onClose={() => setOpen(false)} />
    </>
  );
}
