import type { CompareWith } from "../../../api/types/dashboard/CompareWith";
import { addDays, daysBetween, monthName, monthOffset, monthOnly, shortDate } from "../../../shared/lib/dates.ts";
import { tr } from "../../../shared/language/tr.ts";

export type PeriodKind = "month" | "year" | "range";
export interface Period {
  kind: PeriodKind;
  from: string;
  to: string;
  compare: CompareWith;
}

const monthEnd = (f: string) => addDays(monthOffset(f, 1), -1);
export const monthOf = (day: string, compare: CompareWith = "previous"): Period => ({ kind: "month", from: monthOffset(day, 0), to: monthEnd(day), compare });
export const yearOf = (day: string, compare: CompareWith = "previous"): Period => ({ kind: "year", from: `${day.slice(0, 4)}-01-01`, to: `${day.slice(0, 4)}-12-31`, compare });

export function rangeOf(from: string, to: string, compare: CompareWith): Period {
  if (to < from) [from, to] = [to, from];
  return { kind: "range", from, to, compare };
}

const isDay = (s: string | null): s is string => s !== null && /^(19[9]\d|20\d\d)-\d\d-\d\d$/.test(s) && !Number.isNaN(Date.parse(s)) && addDays(s, 0) === s;

/** From the address, so that going back returns to the same period. */
export function readPeriod(search: string, today: string): Period {
  const q = new URLSearchParams(search);
  const [from, to] = [q.get("desde"), q.get("hasta")];
  const compare = q.get("comparar") === "anio" ? "year" : "previous";
  if (!isDay(from) || !isDay(to) || to < from) return monthOf(today, compare);
  if (q.get("fechas") === null) {
    if (from === monthOffset(from, 0) && to === monthEnd(from)) return monthOf(from, compare);
    if (from.endsWith("-01-01") && to === `${from.slice(0, 4)}-12-31`) return yearOf(from, compare);
  }
  return rangeOf(from, to, compare);
}

export function periodPath(p: Period, today: string): string {
  const q = new URLSearchParams();
  const current = monthOf(today);
  if (p.kind !== "month" || p.from !== current.from) {
    q.set("desde", p.from);
    q.set("hasta", p.to);
  }
  // Dates typed by hand stay as such even if they add up to a month.
  if (p.kind === "range") q.set("fechas", "");
  if (p.compare === "year") q.set("comparar", "anio");
  return q.size ? `/?${q}` : "/";
}

export function step(p: Period, n: 1 | -1): Period {
  if (p.kind === "month") return monthOf(monthOffset(p.from, n), p.compare);
  if (p.kind === "year") return yearOf(monthOffset(p.from, 12 * n), p.compare);
  const days = (daysBetween(p.from, p.to) + 1) * n;
  return { ...p, from: addDays(p.from, days), to: addDays(p.to, days) };
}

const spanOf = (from: string, to: string) => (from === to ? tr("del {date}", { date: shortDate(from) }) : tr("del {date} al {date2}", { date: shortDate(from), date2: shortDate(to) }));

export function titleOf(p: Period, today: string): string {
  if (p.kind === "year") return tr("de {period}", { period: p.from.slice(0, 4) });
  if (p.kind === "range") return spanOf(p.from, p.to);
  return tr("de {period}", { period: p.from.slice(0, 4) === today.slice(0, 4) ? monthOnly(p.from) : monthName(p.from) });
}

/** The other side of the comparison: `noviembre`, `2025`, `el 3 y el 9 de…`. */
export function pairName(p: Period, previous: { from: string; to: string }): string {
  if (p.kind === "year") return previous.from.slice(0, 4);
  if (p.kind === "month") return previous.from.slice(0, 4) === p.from.slice(0, 4) || p.compare === "previous" ? monthOnly(previous.from) : monthName(previous.from);
  return previous.from === previous.to ? shortDate(previous.from) : tr("{date} a {date2}", { date: shortDate(previous.from), date2: shortDate(previous.to) });
}
