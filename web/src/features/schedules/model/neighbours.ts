import { addDays, monthOffset } from "../../../shared/lib/dates.ts";
import type { Entry } from "./month.ts";
import { weeksOf } from "./schedules.ts";

export const lastDayOf = (month: string) => addDays(monthOffset(month, 1), -1);

/**
 * What the grid of a month shows: its own things, and those of the days of the months beside it that fill its first
 * and last week. Only `own` counts for the month.
 */
export function shownEntries(month: string, main: Entry[], before: Entry[], after: Entry[]): { own: Entry[]; visible: Entry[] } {
  const days = new Set(weeksOf(month).flat());
  const next = monthOffset(month, 1);
  const own = main.filter((e) => e.date >= month && e.date < next);
  const beside = [...before.filter((e) => e.date < month), ...after.filter((e) => e.date >= next)];
  return { own, visible: [...own, ...beside.filter((e) => days.has(e.date))] };
}
