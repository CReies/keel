import { useState } from "react";
import { useCalendar } from "../features/schedules/facades/calendar.ts";
import { useSchedules } from "../features/schedules/facades/schedules.ts";
import type { CalendarItem } from "../api/types/CalendarItem";
import type { Schedule } from "../api/types/Schedule";
import { addDays, dayAndMonth, dayName, monthName, monthOffset, today } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { useWide } from "../shared/lib/media.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { itemPath, weeksOf } from "./model.ts";
import { AgendaRow } from "./rows.tsx";

const DAYS = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"];

export function CalendarPage() {
  const current = monthOffset(today(), 0);
  const [month, setMonth] = useState(current);
  const q = useCalendar(month, addDays(monthOffset(month, 1), -1));
  const { data } = useSchedules();
  const wide = useWide();
  const name = monthName(month);
  return (
    <>
      <Link className="back" href="/programados">
        Programados
      </Link>
      <header className="head">
        <h1 className="month-title" aria-live="polite">{name}</h1>
        <div className="steps">
          <button type="button" className="button quiet" aria-label="Mes anterior" onClick={() => setMonth(monthOffset(month, -1))}>
            Anterior
          </button>
          {month !== current && (
            <button type="button" className="button quiet" onClick={() => setMonth(current)}>
              Hoy
            </button>
          )}
          <button type="button" className="button quiet" aria-label="Mes siguiente" onClick={() => setMonth(monthOffset(month, 1))}>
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
          {q.data.totals.map((t) => (
            <p key={t.currency}>
              Por pagar: <strong><Amount value={t.to_pay} currency={t.currency} /></strong>
              {t.to_receive > 0 && <>. Por recibir: <strong><Amount value={t.to_receive} currency={t.currency} /></strong></>}.
            </p>
          ))}
          {q.data.overdue.length > 0 && (
            <section className="overdue" aria-labelledby="t-overdue">
              <h2 id="t-overdue">De antes</h2>
              <ul>
                {q.data.overdue.map((i) => (
                  <AgendaRow key={i.id + i.date} item={i} schedule={find(data?.schedules, i)} showDate />
                ))}
              </ul>
            </section>
          )}
          {wide ? <Grid month={month} items={q.data.items} /> : <Marks month={month} items={q.data.items} />}
          {q.data.items.length ? (
            // On the computer the grid already names each one: only what asks for an answer is repeated.
            <Days items={wide ? q.data.items.filter((i) => i.status === "due") : q.data.items} schedules={data?.schedules} />
          ) : (
            <p className="muted">Nada programado en {name}.</p>
          )}
        </>
      )}
    </>
  );
}

const find = (list: Schedule[] | undefined, i: CalendarItem) => (i.source === "schedule" ? list?.find((s) => s.id === i.id) : undefined);

function Days({ items, schedules }: { items: CalendarItem[]; schedules: Schedule[] | undefined }) {
  return [...Map.groupBy(items, (i) => i.date)].map(([date, list]) => (
    <section key={date} className="agenda-day">
      <h2>{dayName(date)}</h2>
      <ul>
        {list.map((i) => (
          <AgendaRow key={i.id} item={i} schedule={find(schedules, i)} />
        ))}
      </ul>
    </section>
  ));
}

function Grid({ month, items }: { month: string; items: CalendarItem[] }) {
  const byDay = Map.groupBy(items, (i) => i.date);
  const now = today();
  return (
    <table className="calendar">
      <caption className="sr-only">{monthName(month)}</caption>
      <thead>
        <tr>
          {DAYS.map((d) => (
            <th key={d} scope="col">
              {d}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {weeksOf(month).map((week, n) => (
          <tr key={n}>
            {week.map((date, d) => (
              <td key={d} aria-current={date === now ? "date" : undefined}>
                {date && (
                  <>
                    <time dateTime={date} aria-label={dayAndMonth(date)}>
                      {Number(date.slice(8))}
                    </time>
                    <ul>
                      {byDay.get(date)?.map((i) => (
                        <li key={i.id}>
                          <Link className={`event ${i.status}`} href={itemPath(i)}>
                            <span>
                              {i.status !== "upcoming" && (
                                <>
                                  <span aria-hidden="true">{i.status === "due" ? "! " : "✓ "}</span>
                                  <span className="sr-only">{i.status === "due" ? "Pendiente: " : "Registrado: "}</span>
                                </>
                              )}
                              {i.name}
                            </span>
                            <Amount value={i.amount} currency={i.currency} signed={i.kind === "income"} />
                          </Link>
                        </li>
                      ))}
                    </ul>
                  </>
                )}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/** On the phone, where the month is loaded. The list below says the same in words. */
function Marks({ month, items }: { month: string; items: CalendarItem[] }) {
  const byDay = Map.groupBy(items, (i) => i.date);
  const now = today();
  return (
    <div className="marks" aria-hidden="true">
      {DAYS.map((d) => (
        <span key={d} className="muted">
          {d[0]}
        </span>
      ))}
      {weeksOf(month)
        .flat()
        .map((date, n) => {
          const list = date ? byDay.get(date) : undefined;
          const mark = !list ? "" : list.every((i) => i.status === "recorded") ? "recorded" : "open";
          return (
            <span key={n} className={`${mark} ${date === now ? "now" : ""}`}>
              {date && Number(date.slice(8))}
            </span>
          );
        })}
    </div>
  );
}
