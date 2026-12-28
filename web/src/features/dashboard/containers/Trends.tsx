import { useState, type CSSProperties } from "react";
import { useTrends } from "../facades/summary.ts";
import type { CurrencyTrend } from "../../../api/types/CurrencyTrend";
import type { MonthTrend } from "../../../api/types/MonthTrend";
import { monthName } from "../../../shared/lib/dates.ts";
import { format } from "../../../shared/lib/money.ts";
import { useStyle } from "../../appearance/facades/look.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useAmountVisibility } from "../../../shared/lib/amounts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { Cross, Dot, Key, Line, Plot } from "./Plot.tsx";
import { heightOf, scaleOf } from "../model/series.ts";
import { currencyName } from "../../../shared/lib/currencies.ts";

/** The last twelve months: what came in, what was spent and what everything was worth. */
export function Trends({ month }: { month: string }) {
  const q = useTrends(month);
  const list = q.data?.filter((t) => t.months.length > 1) ?? [];
  if (q.isSuccess && !list.length) return null;
  return (
    <section className="trends" aria-labelledby="t-trends">
      <h2 id="t-trends">Mes a mes</h2>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        list.map((t, i) =>
          i === 0 ? (
            <Trend key={t.currency} trend={t} />
          ) : (
            <details key={t.currency}>
              <summary>En {currencyName(t.currency)}</summary>
              <Trend trend={t} />
            </details>
          ),
        )
      )}
    </section>
  );
}

const short = new Intl.DateTimeFormat("es-CO", { timeZone: "UTC", month: "short", year: "2-digit" });
const shortMonth = (f: string) => short.format(new Date(`${f}T00:00:00Z`)).replace(" de ", " ");

function Trend({ trend: { currency, months } }: { trend: CurrencyTrend }) {
  // Both charts read the same month.
  const [chosen, setChosen] = useState<string | null>(null);
  const hidden = useAmountVisibility() === "hidden";
  const inDots = useStyle().chart.kind === "dots";
  const found = months.findIndex((m) => m.from === chosen);
  const index = found < 0 ? months.length - 1 : found;
  const m = months[index]!;
  const moves = months.some((x) => x.income || x.expenses);
  const flows = scaleOf(months.flatMap((x) => [x.income, x.expenses]));
  const worth = scaleOf(months.map((x) => x.worth), false);
  const said = (v: number) => (hidden ? "monto oculto" : format(v, currency));
  const frame = { count: months.length, index, onIndex: (i: number) => setChosen(months[i]!.from), start: shortMonth(months[0]!.from), end: shortMonth(months.at(-1)!.from) };
  const bar = (value: number, className: string) => {
    const [top, bottom] = [heightOf(Math.max(0, value), flows), heightOf(Math.min(0, value), flows)];
    return <span className={value < 0 ? `${className} down` : className} style={{ "--zero": `${100 - heightOf(0, flows)}%`, "--tall": `${bottom - top}%` } as CSSProperties} />;
  };
  return (
    <div className="trend">
      {moves && (
        <figure className="chart">
          <figcaption>
            <h3>Ingresos y gastos</h3>
            <p className="keys">
              <Key className="income bar">Ingresos</Key>
              <Key className="spend bar">Gastos</Key>
              {inDots && <Key className="now bar">Mes elegido</Key>}
            </p>
          </figcaption>
          <Plot {...frame} slots scale={flows} label="Mes de ingresos y gastos" text={`${monthName(m.from)}: ingresos ${said(m.income)}, gastos ${said(m.expenses)}`}>
            <div className="slots" aria-hidden="true">
              {months.map((x, i) => (
                <span key={x.from} className={i === index ? "slot now" : "slot"}>
                  {bar(x.income, "income")}
                  {bar(x.expenses, "spend")}
                </span>
              ))}
            </div>
          </Plot>
        </figure>
      )}
      <figure className="chart">
        <figcaption>
          <h3>Patrimonio al final de cada mes</h3>
        </figcaption>
        <Plot {...frame} scale={worth} label="Mes del patrimonio" text={`${monthName(m.from)}: ${said(m.worth)}`}>
          <Line values={months.map((x) => x.worth)} count={months.length} scale={worth} className="worth" />
          <Cross index={index} count={months.length} />
          <Dot value={m.worth} index={index} count={months.length} scale={worth} className="worth" />
        </Plot>
      </figure>
      <MonthReadout month={m} currency={currency} />
      <MonthTable months={months} currency={currency} />
    </div>
  );
}

const flowPath = (m: MonthTrend, kind: "income" | "expense") => transactionsPath({ kind, from: m.from, to: m.to });

function MonthReadout({ month: m, currency }: { month: MonthTrend; currency: CurrencyTrend["currency"] }) {
  const rest = m.income - m.expenses;
  return (
    <div className="readout" role="group" aria-label="Mes elegido">
      <h3 className="month-title">{monthName(m.from)}</h3>
      <p className="line">
        <Link href={flowPath(m, "income")}>Ingresos</Link>
        <Amount value={m.income} currency={currency} />
      </p>
      <p className="line">
        <Link href={flowPath(m, "expense")}>Gastos</Link>
        <Amount value={m.expenses} currency={currency} />
      </p>
      <p className="line">
        <span>{rest < 0 ? "Gastaste de más" : "Te quedó"}</span>
        <Amount value={Math.abs(rest)} currency={currency} />
      </p>
      <p className="line">
        <span>Patrimonio</span>
        <Amount value={m.worth} currency={currency} />
      </p>
    </div>
  );
}

function MonthTable({ months, currency }: CurrencyTrend) {
  return (
    <details>
      <summary>Ver los meses</summary>
      <div className="data-frame" tabIndex={0} role="region" aria-label="Tabla de los meses">
        <table className="data">
          <thead>
            <tr>
              <th scope="col">Mes</th>
              <th scope="col">Ingresos</th>
              <th scope="col">Gastos</th>
              <th scope="col">Patrimonio</th>
            </tr>
          </thead>
          <tbody>
            {months.toReversed().map((m) => (
              <tr key={m.from}>
                <th scope="row">
                  <Link href={transactionsPath({ from: m.from, to: m.to })}>{shortMonth(m.from)}</Link>
                </th>
                {[m.income, m.expenses, m.worth].map((v, i) => (
                  <td key={i}>
                    <Amount value={v} currency={currency} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </details>
  );
}
