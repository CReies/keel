import type { CalendarItem } from "../api/types/CalendarItem";
import type { Currency } from "../api/types/Currency";
import type { FrequencyUnit } from "../api/types/FrequencyUnit";
import type { Issue } from "../api/types/Issue";
import type { OccurrenceStatus } from "../api/types/OccurrenceStatus";
import type { Recurrence } from "../api/types/Recurrence";
import type { Schedule } from "../api/types/Schedule";
import type { ScheduleStatus } from "../api/types/ScheduleStatus";
import { addDays, dayAndMonth, daysBetween, monthOffset } from "../shared/dates.ts";

export const schedulePath = (id: string) => `/programado?id=${id}`;
export const itemPath = (i: CalendarItem) => 
  i.source === "card" ? `/tarjeta?id=${i.id}` : i.source === "cdt" ? `/cdt?id=${i.id}` : i.source === "loan" ? `/prestamo?id=${i.id}` : schedulePath(i.id);

const UNITS: Record<Exclude<FrequencyUnit, "once" | "half_month">, [string, string]> = {
  day: ["día", "días"],
  week: ["semana", "semanas"],
  month: ["mes", "meses"],
  year: ["año", "años"],
};

export const UNIT_NAME: Record<FrequencyUnit, string> = {
  month: "Cada mes",
  half_month: "Dos veces al mes",
  week: "Cada semana",
  year: "Cada año",
  day: "Cada cierto número de días",
  once: "Una sola vez",
};

/** What is asked about the number, if the unit admits one. */
export const everyLabel = (u: FrequencyUnit) => (u === "once" || u === "half_month" ? null : `Cada cuántos ${UNITS[u][1]}`.replace("cuántos semanas", "cuántas semanas"));

const dayOf = (date: string) => Number(date.slice(8));
export const isMonthEnd = (date: string) => addDays(date, 1).endsWith("-01");

/** `Cada mes, el día 5`, `El 15 y el último día de cada mes`. */
export function frequencyText({ unit, every, start, month_end }: Recurrence): string {
  const day = dayOf(start);
  if (unit === "once") return "Una sola vez";
  if (unit === "half_month") {
    const [early, late] = month_end ? [15, 31] : day > 15 ? [Math.min(day - 15, 15), day] : [day, day + 15];
    return `El ${early} y el ${late === 31 ? "último día" : late} de cada mes`;
  }
  const [one, many] = UNITS[unit];
  const base = every === 1 ? `Cada ${one}` : `Cada ${every} ${many}`;
  if (unit === "month") return `${base}, el ${month_end || day === 31 ? "último día" : `día ${day}`}`;
  if (unit === "year") return `${base}, el ${month_end ? "último día de febrero" : dayAndMonth(start)}`;
  return base;
}

/** The question about the end of the month, only when the date leaves a doubt. */
export function monthEndQuestion(unit: FrequencyUnit, start: string): string | null {
  const last = isMonthEnd(start);
  if (unit === "half_month") return last || dayOf(start) === 15 ? "El 15 y el último día del mes" : null;
  if (unit === "month") return last && dayOf(start) < 31 ? "Siempre el último día del mes" : null;
  if (unit === "year") return last && start.slice(5, 7) === "02" ? "Siempre el último día de febrero" : null;
  return null;
}

/** What is typed about the dates. */
export interface DatesDraft {
  unit: FrequencyUnit;
  every: string;
  start: string;
  monthEnd: boolean;
  until: string;
}

/** Starts from the next date and not from the first one, which may be years behind. */
export function draftOfDates(s: Schedule | undefined, today: string): DatesDraft {
  if (!s) return { unit: "month", every: "1", start: today, monthEnd: false, until: "" };
  const r = s.recurrence;
  return {
    unit: r.unit,
    every: String(r.every),
    start: s.pending[0]?.date ?? s.next?.date ?? r.start,
    // A 31 seen from April is a 30: it still is the last day.
    monthEnd: r.month_end || (r.unit === "month" && dayOf(r.start) === 31),
    until: r.until ?? "",
  };
}

export const parseEvery = (text: string) => (/^\d{1,3}$/.test(text.trim()) && Number(text) >= 1 && Number(text) <= 366 ? Number(text) : null);

/** Without changes in the dates, the original ones are sent: the 31st is not lost by editing in February. */
export function recurrenceOf(d: DatesDraft, initial: DatesDraft, s: Schedule | undefined): Recurrence | null {
  const until = d.unit !== "once" && d.until ? d.until : null;
  const same = d.unit === initial.unit && d.every === initial.every && d.start === initial.start && d.monthEnd === initial.monthEnd;
  if (s && same) return { ...s.recurrence, until };
  const every = everyLabel(d.unit) ? parseEvery(d.every) : 1;
  if (every === null) return null;
  return { unit: d.unit, every, start: d.start, month_end: d.monthEnd && monthEndQuestion(d.unit, d.start) !== null, until };
}

export const ISSUE_TEXT: Record<Issue, string> = {
  account_archived: "No se registró: la cuenta está archivada.",
  closed_period: "No se registró solo: la cuenta ya está cuadrada hasta una fecha posterior.",
  possible_duplicate: "No se registró solo: hay un movimiento parecido.",
};

export const OCCURRENCE_TEXT: Record<OccurrenceStatus, string> = {
  recorded: "Registrado",
  linked: "Enlazado a un movimiento",
  skipped: "Omitido",
  paused: "En pausa",
  deleted: "Movimiento eliminado",
};

export const STATUS_TEXT: Record<ScheduleStatus, string> = { active: "Activo", paused: "En pausa", cancelled: "Cancelado" };

/** How much it went up, in whole percent. Never zero. */
export const percentUp = (previous: number, amount: number) => Math.max(1, Math.round(((amount - previous) / previous) * 100));

/** An average does not need cents in pesos. */
export const rounded = (value: number, currency: Currency) => (currency === "COP" ? Math.round(value / 100) * 100 : value);

/** `hoy`, `mañana`, `en 5 días`, `hace 2 días`. */
export function relativeDay(date: string, today: string): string {
  const n = daysBetween(today, date);
  if (n === 0) return "hoy";
  if (n === 1) return "mañana";
  if (n === -1) return "ayer";
  return n > 0 ? `en ${n} días` : `hace ${-n} días`;
}

/** The weeks of a month from Monday to Sunday. `null` outside the month. */
export function weeksOf(month: string): (string | null)[][] {
  const length = daysBetween(month, monthOffset(month, 1));
  const lead = (new Date(`${month}T00:00:00Z`).getUTCDay() + 6) % 7;
  const cells = [...Array<null>(lead).fill(null), ...Array.from({ length }, (_, i) => addDays(month, i))];
  return Array.from({ length: Math.ceil(cells.length / 7) }, (_, w) => Array.from({ length: 7 }, (_, d) => cells[w * 7 + d] ?? null));
}
