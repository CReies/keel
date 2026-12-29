import { ApiError } from "../../../../shared/lib/errors.ts";
import { monthName, today } from "../../../../shared/lib/dates.ts";
import { useWide } from "../../../../shared/lib/device/media.ts";
import { Failure, Loading } from "../../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { useMonth } from "../../facades/month.ts";
import { useSchedules } from "../../facades/schedules.ts";
import { scheduleOf } from "../../model/schedules.ts";
import { Grid } from "../../ui/calendar/Grid.tsx";
import { Legend } from "../../ui/calendar/Mark.tsx";
import { Marks } from "../../ui/calendar/Marks.tsx";
import { MonthSlide } from "../../ui/calendar/MonthSlide.tsx";
import { AgendaRow } from "../AgendaRow.tsx";
import { DayList } from "./DayList.tsx";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

type Props = { month: string; day: string | undefined; onSelect: (date: string) => void; onMove: (months: number) => void };

/** What already happened and what is coming in a month. */
export function Month({ month, day, onSelect, onMove }: Props) {
  const { calendar, recorded, own, visible } = useMonth(month);
  const { data } = useSchedules();
  const wide = useWide();
  if (calendar.isPending || recorded.isPending) return <Loading />;
  // With one of the two, the month is still worth seeing.
  const failed = [calendar, recorded].find((q) => q.isError);
  const retry = () => void Promise.all([calendar.refetch(), recorded.refetch()]);
  if (calendar.isError && recorded.isError) return <Failure error={calendar.error} onRetry={retry} />;
  const byDay = Map.groupBy(visible, (e) => e.date);
  const now = today();
  const selected = day ?? (now.startsWith(month.slice(0, 7)) ? now : (own[0]?.date ?? month));
  const shown = { month, byDay, selected, onSelect };
  const overdue = calendar.data?.overdue ?? [];
  // While the asked month arrives there is nothing to say about it.
  const empty = !own.length && !calendar.isPlaceholderData && !recorded.isPlaceholderData;
  return (
    <>
      {failed && <Missing error={failed.error} onRetry={retry} />}
      {calendar.data?.totals.map((t) => (
        <p key={t.currency}>
          {rich("Por pagar: {amount}.", { amount: <strong><Amount value={t.to_pay} currency={t.currency} /></strong> })}
          {t.to_receive > 0 && <>{" "}{rich("Por recibir: {amount}.", { amount: <strong><Amount value={t.to_receive} currency={t.currency} /></strong> })}</>}
        </p>
      ))}
      <MonthSlide month={month} onMove={onMove}>
        {wide ? <Grid {...shown} /> : <Marks {...shown} />}
      </MonthSlide>
      <Legend />
      {empty && <p className="muted">{tr("Nada en {month}.", { month: monthName(month) })}</p>}
      <DayList date={selected} list={byDay.get(selected) ?? []} schedules={data?.schedules} />
      {overdue.length > 0 && (
        <section className="overdue" aria-labelledby="t-overdue">
          <h2 id="t-overdue">{tr("De antes")}</h2>
          <ul>
            {overdue.map((i) => (
              <AgendaRow key={i.id + i.date} item={i} schedule={scheduleOf(data?.schedules, i)} showDate />
            ))}
          </ul>
        </section>
      )}
    </>
  );
}

function Missing({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  if (error instanceof ApiError && error.code === "offline") return <p className="muted">{tr("Sin conexión, puede faltar algo de este mes.")}</p>;
  return <Failure error={error} onRetry={onRetry} />;
}
