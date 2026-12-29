import { today } from "../../../../shared/lib/dates.ts";
import { DAYS, weeksOf } from "../../model/schedules.ts";
import { dayLabel } from "../../model/month.ts";
import type { MonthProps } from "./Grid.tsx";
import { Mark } from "./Mark.tsx";

const STATES = ["recorded", "upcoming", "due"] as const;

/** On the phone, a mark for each kind of thing a day has. */
export function Marks({ month, byDay, selected, onSelect }: MonthProps) {
  const now = today();
  return (
    <div className="marks">
      {DAYS.map((d) => (
        <span key={d} className="muted" aria-hidden="true">
          {d[0]}
        </span>
      ))}
      {weeksOf(month)
        .flat()
        .map((date) => {
          const list = byDay.get(date) ?? [];
          return (
            <button
              key={date}
              type="button"
              className={date.startsWith(month.slice(0, 7)) ? undefined : "outside"}
              aria-label={dayLabel(date, list)}
              aria-pressed={date === selected}
              aria-current={date === now ? "date" : undefined}
              onClick={() => onSelect(date)}
            >
              {Number(date.slice(8))}
              <span className="kind-marks">
                {STATES.filter((s) => list.some((e) => e.state === s)).map((s) => (
                  <Mark key={s} state={s} />
                ))}
              </span>
            </button>
          );
        })}
    </div>
  );
}
