import type { CalendarItem } from "../../../api/types/schedules/CalendarItem";
import type { CalendarSource } from "../../../api/types/schedules/CalendarSource";
import type { Candidate } from "../../../api/types/schedules/Candidate";
import type { Currency } from "../../../api/types/shared/Currency";
import type { FrequencyUnit } from "../../../api/types/schedules/FrequencyUnit";
import type { Issue } from "../../../api/types/schedules/Issue";
import type { OccurrenceStatus } from "../../../api/types/schedules/OccurrenceStatus";
import type { PastOccurrence } from "../../../api/types/schedules/PastOccurrence";
import type { Recurrence } from "../../../api/types/schedules/Recurrence";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import type { ScheduleStatus } from "../../../api/types/schedules/ScheduleStatus";
import { addDays, dayAndMonth, daysBetween, monthOffset, relativeDay, shortDate } from "../../../shared/lib/dates.ts";
import { hasCents } from "../../../shared/lib/money/currencies.ts";
import { tr } from "../../../shared/language/tr.ts";

export const schedulePath = (id: string) => `/programado?id=${id}`;
const PAGE: Record<CalendarSource, string> = { schedule: "programado", card: "tarjeta", cdt: "cdt", loan: "prestamo" };
export const itemPath = (i: CalendarItem) => `/${PAGE[i.source]}?id=${i.id}`;

/** A date that can be answered. */
export interface OpenDate {
  date: string;
  amount: number;
  candidate: Candidate | null;
}

const UNITS: Record<Exclude<FrequencyUnit, "once" | "half_month">, [string, string]> = {
  day: [tr("día"), tr("días")],
  week: [tr("semana"), tr("semanas")],
  month: [tr("mes"), tr("meses")],
  year: [tr("año"), tr("años")],
};

export const UNIT_NAME: Record<FrequencyUnit, string> = {
  month: tr("Cada mes"),
  half_month: tr("Dos veces al mes"),
  week: tr("Cada semana"),
  year: tr("Cada año"),
  day: tr("Cada cierto número de días"),
  once: tr("Una sola vez"),
};

const EVERY: Record<keyof typeof UNITS, string> = {
  day: tr("Cada cuántos días"),
  week: tr("Cada cuántas semanas"),
  month: tr("Cada cuántos meses"),
  year: tr("Cada cuántos años"),
};
/** What is asked about the number, if the unit admits one. */
export const everyLabel = (u: FrequencyUnit) => (u === "once" || u === "half_month" ? null : EVERY[u]);

const dayOf = (date: string) => Number(date.slice(8));
export const isMonthEnd = (date: string) => addDays(date, 1).endsWith("-01");

const twiceFrom = (day: number): [number, number] => (day > 15 ? [Math.min(day - 15, 15), day] : [day, day + 15]);

/** `Cada mes, el día 5`, `El 15 y el último día de cada mes`. */
export function frequencyText({ unit, every, start, month_end }: Recurrence): string {
  const day = dayOf(start);
  if (unit === "once") return tr("Una sola vez");
  if (unit === "half_month") {
    const [early, late] = month_end ? [15, 31] : twiceFrom(day);
    return late === 31 ? tr("El {day} y el último día de cada mes", { day: early }) : tr("El {day} y el {day2} de cada mes", { day: early, day2: late });
  }
  const [one, many] = UNITS[unit];
  const base = every === 1 ? tr("Cada {one}", { one }) : tr("Cada {every} {many}", { every, many });
  if (unit === "month") return month_end || day === 31 ? tr("{often}, el último día", { often: base }) : tr("{often}, el día {day}", { often: base, day });
  if (unit === "year") return month_end ? tr("{often}, el último día de febrero", { often: base }) : tr("{often}, el {date}", { often: base, date: dayAndMonth(start) });
  return base;
}

/** The question about the end of the month, only when the date leaves a doubt. */
export function monthEndQuestion(unit: FrequencyUnit, start: string): string | null {
  const last = isMonthEnd(start);
  if (unit === "half_month") return last || dayOf(start) === 15 ? tr("El 15 y el último día del mes") : null;
  if (unit === "month") return last && dayOf(start) < 31 ? tr("Siempre el último día del mes") : null;
  if (unit === "year") return last && start.slice(5, 7) === "02" ? tr("Siempre el último día de febrero") : null;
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
  account_archived: tr("No se registró: la cuenta está archivada."),
  closed_period: tr("No se registró solo: la cuenta ya está cuadrada hasta una fecha posterior."),
  possible_duplicate: tr("No se registró solo: hay un movimiento parecido."),
};

export const OCCURRENCE_TEXT: Record<OccurrenceStatus, string> = {
  recorded: tr("Registrado"),
  linked: tr("Enlazado a un movimiento"),
  skipped: tr("Omitido"),
  paused: tr("En pausa"),
  deleted: tr("Movimiento eliminado"),
};

export const STATUS_TEXT: Record<ScheduleStatus, string> = { active: tr("Activo"), paused: tr("En pausa"), cancelled: tr("Cancelado") };

/** How much it went up, in whole percent. Never zero. */
export const percentUp = (previous: number, amount: number) => Math.max(1, Math.round(((amount - previous) / previous) * 100));

/** An average does not need cents in Colombian pesos, nor where there are none. */
export const rounded = (value: number, currency: Currency) => (currency === "COP" || !hasCents(currency) ? Math.round(value / 100) * 100 : value);

/** The weeks of a month from Monday to Sunday, the first and the last one filled with the days beside it. */
export function weeksOf(month: string): string[][] {
  const length = daysBetween(month, monthOffset(month, 1));
  const lead = (new Date(`${month}T00:00:00Z`).getUTCDay() + 6) % 7;
  return Array.from({ length: Math.ceil((lead + length) / 7) }, (_, w) => Array.from({ length: 7 }, (_, d) => addDays(month, w * 7 + d - lead)));
}

/** The next time of a schedule, or why there is none. */
export function nextText(s: Schedule): string {
  if (s.next) return tr("Próximo: {date}", { date: shortDate(s.next.date) });
  return s.finished ? tr("Terminado") : STATUS_TEXT[s.status];
}

/** What is worth saying about something to pay or receive. */
export function notesOf(i: CalendarItem, now: string, { showDate, card }: { showDate: boolean; card: string }): string {
  return [
    showDate && i.status !== "recorded" && `${shortDate(i.date)}, ${relativeDay(i.date, now)}`,
    originOf(i, now),
    i.status === "recorded" && tr("Registrado"),
    i.on_card && tr("Se carga a {card}", { card }),
    i.source === "schedule" && i.kind === "transfer" && tr("Transferencia"),
  ]
    .filter(Boolean)
    .join(". ");
}

export const isOverdueCard = (i: CalendarItem, now: string) => i.source === "card" && i.status === "due" && i.date < now;

function originOf(i: CalendarItem, now: string) {
  if (isOverdueCard(i, now)) return tr("Pago vencido");
  if (i.source === "card") return i.estimated ? tr("Pago mínimo estimado") : tr("Pago mínimo");
  if (i.source === "cdt") return i.status === "due" ? tr("CDT: ya debió llegar") : tr("Paga tu CDT");
  if (i.source === "loan") return i.date < now ? tr("Préstamo: ya pasó su fecha") : tr("Último día del préstamo");
  return i.status === "due" && tr("Por confirmar");
}

export const scheduleOf = (list: Schedule[] | undefined, i: CalendarItem) => (i.source === "schedule" ? list?.find((s) => s.id === i.id) : undefined);

export const DAYS = [tr("Lunes"), tr("Martes"), tr("Miércoles"), tr("Jueves"), tr("Viernes"), tr("Sábado"), tr("Domingo")];

/** What is wrong with the dates that were typed, if anything. */
export const dateErrors = (d: DatesDraft) => ({
  every: everyLabel(d.unit) && parseEvery(d.every) === null ? tr("Entre 1 y 366.") : undefined,
  until: d.unit !== "once" && d.until && d.until < d.start ? tr("No puede ser antes de la próxima fecha.") : undefined,
});

/** Without anything recorded, it can be deleted without losing history. */
export const isUnused = (history: PastOccurrence[]) => !history.some((o) => o.transaction_id || o.status === "deleted");
