import { useSummary } from "../facades/summary.ts";
import type { CurrencySummary } from "../../../api/types/CurrencySummary";
import type { Summary } from "../../../api/types/Summary";
import { isWaiting } from "../../transactions/model/entries.ts";
import { useOutbox } from "../../transactions/facades/pending.ts";
import { today, monthOffset } from "../../../shared/lib/dates.ts";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { Categories } from "./Categories.tsx";
import { Pace } from "./Pace.tsx";
import { readInside, withInside } from "../model/breakdown.ts";
import { monthOf, pairName, periodPath, rangeOf, readPeriod, step, titleOf, yearOf, type Period } from "../model/period.ts";
import { Trends } from "./Trends.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";

const STEP_NAME = { month: "Mes", year: "Año", range: "Periodo" };

export function Month() {
  const day = today();
  const search = useSearch();
  const period = readPeriod(search, day);
  // The category that was open stays open: that is how one follows it from month to month.
  const go = (p: Period) => navigate(withInside(periodPath(p, day), readInside(search)), { replace: true });
  const q = useSummary(period.from, period.to, period.compare);
  const waiting = useOutbox().some(isWaiting);
  const stepName = STEP_NAME[period.kind];
  return (
    <section className="month" aria-labelledby="t-month">
      <header className="head">
        <h2 id="t-month">Gastos {titleOf(period, day)}</h2>
        <div className="steps">
          <button type="button" className="button quiet" aria-label={`${stepName} anterior`} disabled={period.from <= "1991"} onClick={() => go(step(period, -1))}>
            Anterior
          </button>
          <button type="button" className="button quiet" aria-label={`${stepName} siguiente`} disabled={period.to >= day} onClick={() => go(step(period, 1))}>
            Siguiente
          </button>
        </div>
      </header>
      <PeriodFields period={period} onChange={go} />
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <div className={q.isPlaceholderData ? "month-body old" : "month-body"}>
          {waiting && <p className="muted">Lo que está por enviar todavía no suma aquí.</p>}
          {q.data.currencies.length ? (
            q.data.currencies.map((m) => <MonthFigures key={m.currency} m={m} summary={q.data} period={period} pair={pairName(period, q.data.previous)} />)
          ) : (
            <p className="muted">Sin ingresos ni gastos en estas fechas ni en las que se comparan.</p>
          )}
        </div>
      )}
      <Trends month={period.to > day ? monthOffset(day, 0) : monthOffset(period.to, 0)} />
    </section>
  );
}

function PeriodFields({ period: p, onChange }: { period: Period; onChange: (p: Period) => void }) {
  const day = today();
  // Coming from a year or some dates, the month that was being seen, and not one that has not arrived.
  const around = p.to < day ? p.to : p.from <= day ? day : p.from;
  return (
    <div className="period">
      <select
        aria-label="Periodo"
        value={p.kind}
        onChange={(e) => onChange(e.target.value === "month" ? monthOf(around, p.compare) : e.target.value === "year" ? yearOf(around, p.compare) : rangeOf(p.from, p.to < day ? p.to : day, p.compare))}
      >
        <option value="month">Un mes</option>
        <option value="year">Un año</option>
        <option value="range">Otras fechas</option>
      </select>
      <select aria-label="Comparar con" value={p.compare} onChange={(e) => onChange({ ...p, compare: e.target.value as Period["compare"] })}>
        <option value="previous">Contra {p.kind === "month" ? "el mes anterior" : p.kind === "year" ? "el año anterior" : "los días anteriores"}</option>
        {(p.kind !== "year" || p.compare === "year") && <option value="year">Contra un año antes</option>}
      </select>
      {p.kind === "range" && (
        <>
          <Field label="Desde">
            {(a) => <input {...a} type="date" min="1991-01-01" max={p.to} value={p.from} onChange={(e) => e.target.value >= "1991" && onChange(rangeOf(e.target.value, p.to, p.compare))} />}
          </Field>
          <Field label="Hasta">
            {(a) => <input {...a} type="date" min={p.from} max="2100-12-31" value={p.to} onChange={(e) => e.target.value >= "1991" && onChange(rangeOf(p.from, e.target.value, p.compare))} />}
          </Field>
        </>
      )}
    </div>
  );
}

function PeriodComparison({ m, pair, inProgress }: { m: CurrencySummary; pair: string; inProgress: boolean }) {
  const d = m.expenses - m.previous_expenses;
  if (!m.previous_expenses) return null;
  return (
    <p className="muted">
      {d === 0 ? "Igual que en " : <><Amount value={Math.abs(d)} currency={m.currency} /> {d > 0 ? "más" : "menos"} que en </>}
      {pair}
      {inProgress ? " a esta altura" : ""}.
    </p>
  );
}

function MonthFigures({ m, summary, period, pair }: { m: CurrencySummary; summary: Summary; period: Period; pair: string }) {
  const { from, to } = summary.period;
  return (
    <div className="month-figures">
      <BigFigure className="second-total" value={m.expenses} currency={m.currency} />
      <PeriodComparison m={m} pair={pair} inProgress={to < period.to} />
      <Pace key={`${from}${summary.previous.from}`} m={m} period={summary.period} previous={summary.previous} pair={pair} />
      <Categories m={m} period={summary.period} />
      <p className="line">
        <Link href={`/presupuestos?mes=${from.slice(0, 7)}`}>Presupuestos</Link>
      </p>
      <p className="line total">
        <Link href={transactionsPath({ kind: "income", from, to })}>Ingresos</Link>
        <span className="inflow">
          <Amount value={m.income} currency={m.currency} signed />
        </span>
      </p>
    </div>
  );
}
