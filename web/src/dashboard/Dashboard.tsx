import { useState } from "react";
import { useCategories, useAccounts, useRates, useSummary } from "../api/queries.ts";
import type { Account } from "../api/types/Account";
import type { Currency } from "../api/types/Currency";
import type { CurrencySummary } from "../api/types/CurrencySummary";
import type { Summary } from "../api/types/Summary";
import { isWaiting } from "../offline/entries.ts";
import { useOutbox } from "../offline/outbox.ts";
import { today, monthOffset } from "../shared/dates.ts";
import { Loading, BigFigure, Failure, Field, Amount } from "../shared/ui.tsx";
import { Link, navigate, useSearch } from "../shared/route.tsx";
import { accountPath, groupAccounts, type AccountGroup } from "../accounts/model.ts";
import { GoalsLine } from "../goals/GoalsLine.tsx";
import { Soon } from "../schedules/Soon.tsx";
import { rateText, toPesos } from "../investments/model.ts";
import { shortDate } from "../shared/dates.ts";
import { Pace } from "./Pace.tsx";
import { monthOf, pairName, periodPath, rangeOf, readPeriod, step, titleOf, yearOf, type Period } from "./period.ts";
import { Trends } from "./Trends.tsx";
import { transactionsPath } from "../transactions/model.ts";

export function Dashboard() {
  const q = useAccounts();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const active = q.data.filter((c) => !c.archived);
  if (!active.length) {
    return (
      <div className="empty welcome">
        <h1>Empieza por tus cuentas</h1>
        <p>Agrega cada banco, billetera o efectivo con su saldo de hoy, o importa tus extractos y tu historial de Actual.</p>
        <div className="actions">
          <Link className="button strong" href="/cuentas">
            Agregar cuentas
          </Link>
          <Link className="button" href="/importar">
            Importar
          </Link>
        </div>
      </div>
    );
  }
  const groups = groupAccounts(active);
  return (
    <div className="dashboard">
      <div>
        <section className="holdings" aria-labelledby="t-holdings">
          <h1 id="t-holdings">Tengo en cuentas</h1>
          {[...Map.groupBy(groups, (g) => g.currency)].map(([currency, own], i) => {
            const [only] = own;
            // Another currency with a single account fits on one line: its total is the same figure.
            if (i > 0 && own.length === 1 && only!.accounts.length === 1) {
              return <AccountLine key={currency} account={only!.accounts[0]!} className="other-currency" />;
            }
            return <CurrencyTotal key={currency} currency={currency} groups={own} />;
          })}
          <InPesos accounts={active} />
          <GoalsLine />
        </section>
        <Soon />
      </div>
      <Month />
    </div>
  );
}

/** Everything together, with other currencies at the rate of the day. */
function InPesos({ accounts }: { accounts: Account[] }) {
  const { data: rates = [] } = useRates();
  const foreign = [...new Set(accounts.map((a) => a.currency))].filter((c) => c !== "COP");
  const used = foreign.map((c) => rates.find((r) => r.currency === c));
  if (!foreign.length || used.some((r) => !r)) return null;
  const rateOf = (c: Currency) => rates.find((r) => r.currency === c)!.rate;
  const total = accounts.reduce((s, a) => s + (a.currency === "COP" ? a.value : toPesos(a.value, rateOf(a.currency))), 0);
  return (
    <div className="in-pesos">
      <p className="line total">
        <span>Todo en pesos</span>
        <Amount value={total} />
      </p>
      {used.map((r) => (
        <p key={r!.currency} className="muted">
          {rateText(r!)}, del {shortDate(r!.date)}.
        </p>
      ))}
    </div>
  );
}

const GROUP_NAME = { accounts: "", investments: "Inversiones", lent: "Me deben", cards: "Debo en tarjetas", borrowed: "Debo en préstamos" };

function CurrencyTotal({ currency, groups }: { currency: Currency; groups: AccountGroup[] }) {
  const available = groups.find((g) => g.section === "accounts");
  const rest = groups.filter((g) => g !== available);
  return (
    <div className="sum">
      <BigFigure className="grand-total" value={available?.total ?? 0} currency={currency} />
      <ul>
        {available?.accounts.map((c) => (
          <li key={c.id}>
            <AccountLine account={c} />
          </li>
        ))}
      </ul>
      {rest.map((g) => (
        <details key={g.section} className="sum-group">
          <summary className="line">
            <span>{GROUP_NAME[g.section]}</span>
            <Amount value={g.total} currency={currency} />
          </summary>
          <ul>
            {g.accounts.map((c) => (
              <li key={c.id}>
                <AccountLine account={c} />
              </li>
            ))}
            {g.section === "cards" && (
              <li className="line">
                <Link href="/tarjetas">Ver cupos y pagos</Link>
              </li>
            )}
            {(g.section === "lent" || g.section === "borrowed") && (
              <li className="line">
                <Link href="/prestamos">Ver préstamos</Link>
              </li>
            )}
            {g.section === "investments" && (
              <li className="line">
                <Link href="/inversiones">Ver inversiones</Link>
              </li>
            )}
          </ul>
        </details>
      ))}
      {rest.length > 0 && (
        <p className="line total">
          <span>Patrimonio</span>
          <Amount value={groups.reduce((a, g) => a + g.total, 0)} currency={currency} />
        </p>
      )}
    </div>
  );
}

function AccountLine({ account, className = "" }: { account: Account; className?: string }) {
  return (
    <div className={`line ${className}`}>
      <Link href={accountPath(account)}>{account.name}</Link>
      <Amount value={account.value} currency={account.currency} />
    </div>
  );
}

const STEP_NAME = { month: "Mes", year: "Año", range: "Periodo" };

function Month() {
  const day = today();
  const period = readPeriod(useSearch(), day);
  const go = (p: Period) => navigate(periodPath(p, day), { replace: true });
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

const SHOWN = 7;

function MonthFigures({ m, summary, period, pair }: { m: CurrencySummary; summary: Summary; period: Period; pair: string }) {
  const { data: categories = [] } = useCategories();
  const [showAll, setShowAll] = useState(false);
  const { from, to } = summary.period;
  const largest = Math.max(1, ...m.categories.flatMap((c) => [c.total, c.previous]));
  const list = showAll ? m.categories : m.categories.slice(0, SHOWN);
  const width = (v: number) => `${Math.max(0, (v / largest) * 100)}%`;
  return (
    <div className="month-figures">
      <BigFigure className="second-total" value={m.expenses} currency={m.currency} />
      <PeriodComparison m={m} pair={pair} inProgress={to < period.to} />
      <Pace key={`${from}${summary.previous.from}`} m={m} period={summary.period} previous={summary.previous} pair={pair} />
      <ul className="bars">
        {list.map((c) => (
          <li key={c.category_id ?? "none"}>
            <Link
              className="category-bar"
              href={transactionsPath(
                c.category_id ? { category_id: c.category_id, from, to } : { category_id: "none", kind: "expense", from, to },
              )}
            >
              <span>{categories.find((k) => k.id === c.category_id)?.name ?? "Sin categoría"}</span>
              <Amount value={c.total} currency={m.currency} />
              <span className="track" aria-hidden="true">
                <span style={{ width: width(c.total) }} />
              </span>
              {c.previous > 0 && (
                <span className="before muted">
                  antes <Amount value={c.previous} currency={m.currency} />
                </span>
              )}
            </Link>
          </li>
        ))}
      </ul>
      {m.categories.length > SHOWN && (
        <button type="button" className="button quiet" onClick={() => setShowAll(!showAll)}>
          {showAll ? "Ver menos" : `Ver las ${m.categories.length} categorías`}
        </button>
      )}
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
