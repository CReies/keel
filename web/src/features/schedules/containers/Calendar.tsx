import { useState } from "react";
import type { CalendarItem } from "../../../api/types/CalendarItem";
import type { Schedule } from "../../../api/types/Schedule";
import { addDays, dayName, monthName, monthOffset, today } from "../../../shared/lib/dates.ts";
import { useWide } from "../../../shared/lib/media.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useCalendar } from "../facades/calendar.ts";
import { useSchedules } from "../facades/schedules.ts";
import { scheduleOf } from "../model/schedules.ts";
import { Grid } from "../ui/Grid.tsx";
import { Marks } from "../ui/Marks.tsx";
import { AgendaRow } from "./AgendaRow.tsx";

export function CalendarPage() {
  const current = monthOffset(today(), 0);
  const [month, setMonth] = useState(current);
  return (
    <>
      <Link className="back" href="/programados">
        Programados
      </Link>
      <header className="head">
        <h1 className="month-title" aria-live="polite">{monthName(month)}</h1>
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
      <Month month={month} />
    </>
  );
}

function Month({ month }: { month: string }) {
  const q = useCalendar(month, addDays(monthOffset(month, 1), -1));
  const { data } = useSchedules();
  const wide = useWide();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const { totals, overdue, items } = q.data;
  // On the computer the grid already names each one: only what asks for an answer is repeated.
  const listed = wide ? items.filter((i) => i.status === "due") : items;
  return (
    <>
      {totals.map((t) => (
        <p key={t.currency}>
          Por pagar: <strong><Amount value={t.to_pay} currency={t.currency} /></strong>
          {t.to_receive > 0 && <>. Por recibir: <strong><Amount value={t.to_receive} currency={t.currency} /></strong></>}.
        </p>
      ))}
      {overdue.length > 0 && (
        <section className="overdue" aria-labelledby="t-overdue">
          <h2 id="t-overdue">De antes</h2>
          <ul>
            {overdue.map((i) => (
              <AgendaRow key={i.id + i.date} item={i} schedule={scheduleOf(data?.schedules, i)} showDate />
            ))}
          </ul>
        </section>
      )}
      {wide ? <Grid month={month} items={items} /> : <Marks month={month} items={items} />}
      {items.length ? <Days items={listed} schedules={data?.schedules} /> : <p className="muted">Nada programado en {monthName(month)}.</p>}
    </>
  );
}

function Days({ items, schedules }: { items: CalendarItem[]; schedules: Schedule[] | undefined }) {
  return [...Map.groupBy(items, (i) => i.date)].map(([date, list]) => (
    <section key={date} className="agenda-day">
      <h2>
        <Day date={date}>{dayName(date)}</Day>
      </h2>
      <ul>
        {list.map((i) => (
          <AgendaRow key={i.id} item={i} schedule={scheduleOf(schedules, i)} />
        ))}
      </ul>
    </section>
  ));
}
