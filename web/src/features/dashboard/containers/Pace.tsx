import { useState } from "react";
import type { CurrencySummary } from "../../../api/types/dashboard/CurrencySummary";
import type { DateRange } from "../../../api/types/dashboard/DateRange";
import { addDays, shortDate } from "../../../shared/lib/dates.ts";
import { format } from "../../../shared/lib/money/money.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useAmountVisibility } from "../../../shared/lib/money/amounts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { Cross, Dot, Key, Line, Plot } from "./Plot.tsx";
import { accumulate, scaleOf } from "../model/series.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** How fast the money goes, against the other period. */
export function Pace({ m, period, previous, pair }: { m: CurrencySummary; period: DateRange; previous: DateRange; pair: string }) {
  const now = accumulate(m.days, period.from, period.to);
  const before = m.previous_days.length ? accumulate(m.previous_days, previous.from, previous.to) : [];
  const count = Math.max(now.length, before.length);
  const [chosen, setChosen] = useState<number | null>(null);
  const hidden = useAmountVisibility() === "hidden";
  if (count < 2 || (!m.days.length && !m.previous_days.length)) return null;
  const index = Math.min(chosen ?? now.length - 1, count - 1);
  const scale = scaleOf([...now, ...before]);
  const value = now[index];
  const earlier = before[index];
  const day = addDays(period.from, index);
  const ofDay = m.days.find((d) => d.date === day);
  const said = (v: number) => (hidden ? tr("monto oculto") : format(v, m.currency));
  const text = [value !== undefined && `${shortDate(day)}: ${said(value)}`, earlier !== undefined && tr("antes, {amount}", { amount: said(earlier) })].filter(Boolean).join("; ");
  return (
    <figure className="chart">
      <figcaption>
        <h3>{tr("Gasto acumulado")}</h3>
        <p className="keys">
          <Key className="spend">{tr("Este periodo")}</Key>
          {before.length > 0 && <Key className="before">{pair}</Key>}
        </p>
      </figcaption>
      <Plot scale={scale} count={count} index={index} onIndex={setChosen} label={tr("Día del gasto acumulado")} text={text} start={shortDate(period.from)} end={shortDate(addDays(period.from, count - 1))}>
        <Line values={before} count={count} scale={scale} className="before" />
        <Line values={now} count={count} scale={scale} className="spend" />
        <Cross index={index} count={count} />
        <Dot value={earlier} index={index} count={count} scale={scale} className="before" />
        <Dot value={value} index={index} count={count} scale={scale} className="spend" />
      </Plot>
      <div className="readout">
        {value !== undefined && (
          <p>
            {rich("Al {date} ibas en {amount}.", { date: shortDate(day), amount: <strong><Amount value={value} currency={m.currency} /></strong> })}
            {earlier !== undefined && <span className="muted">{" "}{rich("Antes, en {amount}.", { amount: <Amount value={earlier} currency={m.currency} /> })}</span>}
          </p>
        )}
        {value === undefined && earlier !== undefined && (
          <p className="muted">
            {rich("Al {date} ibas en {amount}.", { date: shortDate(addDays(previous.from, index)), amount: <Amount value={earlier} currency={m.currency} /> })}
          </p>
        )}
        {ofDay ? (
          <Link href={transactionsPath({ from: day, to: day })}>
            {rich("Ver ese día: {amount}", { amount: <Amount value={ofDay.total} currency={m.currency} /> })}
          </Link>
        ) : (
          <span className="muted">{tr("Sin gastos ese día.")}</span>
        )}
      </div>
      {m.days.length > 0 && <DayTable m={m} />}
    </figure>
  );
}

function DayTable({ m }: { m: CurrencySummary }) {
  const [open, setOpen] = useState(false);
  let total = 0;
  return (
    <details onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary>{tr("Ver los días")}</summary>
      {open && (
        <table className="data">
          <thead>
            <tr>
              <th scope="col">{tr("Día")}</th>
              <th scope="col">{tr("Gasto")}</th>
              <th scope="col">{tr("Acumulado")}</th>
            </tr>
          </thead>
          <tbody>
            {m.days.map((d) => (
              <tr key={d.date}>
                <th scope="row">
                  <Link href={transactionsPath({ from: d.date, to: d.date })}>{shortDate(d.date)}</Link>
                </th>
                <td>
                  <Amount value={d.total} currency={m.currency} />
                </td>
                <td>
                  <Amount value={(total += d.total)} currency={m.currency} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </details>
  );
}
