import type { CalendarItem } from "../../../api/types/CalendarItem";
import { today } from "../../../shared/lib/dates.ts";
import { DAYS, weeksOf } from "../model/schedules.ts";

/** On the phone, where the month is loaded. The list below says the same in words. */
export function Marks({ month, items }: { month: string; items: CalendarItem[] }) {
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
          const mark = markOf(date ? byDay.get(date) : undefined);
          return (
            <span key={n} className={`${mark} ${date === now ? "now" : ""}`}>
              {date && Number(date.slice(8))}
            </span>
          );
        })}
    </div>
  );
}

function markOf(list: CalendarItem[] | undefined) {
  if (!list) return "";
  return list.every((i) => i.status === "recorded") ? "recorded" : "open";
}
