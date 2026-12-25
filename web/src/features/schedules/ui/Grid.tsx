import type { CalendarItem } from "../../../api/types/CalendarItem";
import { dayAndMonth, monthName, today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { DAYS, itemPath, weeksOf } from "../model/schedules.ts";

/** The month in weeks, with what is in each day. */
export function Grid({ month, items }: { month: string; items: CalendarItem[] }) {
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
                {date && <Cell date={date} items={byDay.get(date)} />}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

const Cell = ({ date, items }: { date: string; items: CalendarItem[] | undefined }) => (
  <>
    <time dateTime={date} aria-label={dayAndMonth(date)}>
      {Number(date.slice(8))}
    </time>
    <ul>
      {items?.map((i) => (
        <li key={i.id}>
          <Link className={`event ${i.status}`} href={itemPath(i)}>
            <span>
              {i.status !== "upcoming" && <Status {...STATUS[i.status]} />}
              {i.name}
            </span>
            <Amount value={i.amount} currency={i.currency} signed={i.kind === "income"} />
          </Link>
        </li>
      ))}
    </ul>
  </>
);

const STATUS = { due: { mark: "! ", text: "Pendiente: " }, recorded: { mark: "✓ ", text: "Registrado: " } };
const Status = ({ mark, text }: { mark: string; text: string }) => (
  <>
    <span aria-hidden="true">{mark}</span>
    <span className="sr-only">{text}</span>
  </>
);
