import type { DayExpense } from "../../../api/types/dashboard/DayExpense";
import { addDays, daysBetween } from "../../../shared/lib/dates.ts";

/** What had been spent at the end of each day of the period. */
export function accumulate(days: DayExpense[], from: string, to: string): number[] {
  const byDay = new Map(days.map((d) => [d.date, d.total]));
  let total = 0;
  return Array.from({ length: daysBetween(from, to) + 1 }, (_, i) => (total += byDay.get(addDays(from, i)) ?? 0));
}

export interface Scale {
  min: number;
  max: number;
  ticks: number[];
}

/** Round marks that hold every value, in cents. With `fromZero`, bars start where they should. */
export function scaleOf(values: number[], fromZero = true): Scale {
  let low = Math.min(...values, ...(fromZero ? [0] : []));
  let high = Math.max(...values, ...(fromZero ? [0] : []));
  if (low === high) {
    const around = Math.max(100, Math.abs(high) * 0.1);
    if (!fromZero || low !== 0) low -= around;
    high += around;
  }
  const rough = (high - low) / 3;
  const power = 10 ** Math.floor(Math.log10(rough));
  const size = [1, 2, 2.5, 5, 10].map((m) => m * power).find((s) => s >= rough)!;
  const first = Math.floor(low / size);
  const last = Math.ceil(high / size);
  const ticks = Array.from({ length: last - first + 1 }, (_, i) => (first + i) * size);
  return { min: ticks[0]!, max: ticks.at(-1)!, ticks };
}

/** From the top, from 0 to 100. */
export const heightOf = (value: number, s: Scale) => ((s.max - value) / (s.max - s.min)) * 100;
