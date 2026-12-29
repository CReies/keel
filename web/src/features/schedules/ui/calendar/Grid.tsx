import { monthName, today } from "../../../../shared/lib/dates.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { DAYS, weeksOf } from "../../model/schedules.ts";
import { dayLabel, IN_CELL, type Entry } from "../../model/month.ts";
import { tr } from "../../../../shared/language/tr.ts";

export interface MonthProps {
  month: string;
  byDay: Map<string, Entry[]>;
  selected: string;
  onSelect: (date: string) => void;
}

/** The month in weeks, with the first things of each day. Choosing a day lists all of them. */
export function Grid({ month, byDay, selected, onSelect }: MonthProps) {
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
            {week.map((date) => (
              <td key={date}>
                <button
                  type="button"
                  className={date.startsWith(month.slice(0, 7)) ? "day-cell" : "day-cell outside"}
                  aria-label={dayLabel(date, byDay.get(date) ?? [])}
                  aria-pressed={date === selected}
                  aria-current={date === now ? "date" : undefined}
                  onClick={() => onSelect(date)}
                >
                  <Cell date={date} list={byDay.get(date) ?? []} />
                </button>
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

const Cell = ({ date, list }: { date: string; list: Entry[] }) => (
  <>
    <time dateTime={date}>{Number(date.slice(8))}</time>
    {list.slice(0, IN_CELL).map((e) => (
      <span key={e.key} className={`event ${e.state}`}>
        <span className="event-name">
          {e.state === "due" && "! "}
          {e.name}
        </span>
        <Amount value={e.amount} currency={e.currency} signed={e.signed} />
      </span>
    ))}
    {list.length > IN_CELL && <span className="event-more">{tr("+{value} más", { value: list.length - IN_CELL })}</span>}
  </>
);
