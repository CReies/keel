/** Dates as `YYYY-MM-DD` text, without a time zone. */
const formatter = (o: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat("es-CO", { timeZone: "UTC", ...o });
const DAY = formatter({ weekday: "long", day: "numeric", month: "long" });
const DAY_WITH_YEAR = formatter({ day: "numeric", month: "long", year: "numeric" });
const SHORT = formatter({ day: "numeric", month: "short", year: "numeric" });
const MONTH = formatter({ month: "long", year: "numeric" });
const MONTH_ONLY = formatter({ month: "long" });

const asDate = (f: string) => new Date(`${f}T00:00:00Z`);
const asText = (d: Date) => d.toISOString().slice(0, 10);

export const today = () => new Intl.DateTimeFormat("en-CA", { timeZone: "America/Bogota" }).format(new Date());

export function addDays(f: string, days: number): string {
  const d = asDate(f);
  d.setUTCDate(d.getUTCDate() + days);
  return asText(d);
}

/** First day of the month that is `n` months away from the month of `f`. */
export function monthOffset(f: string, n: number): string {
  const d = asDate(`${f.slice(0, 7)}-01`);
  d.setUTCMonth(d.getUTCMonth() + n);
  return asText(d);
}

export function dayName(f: string): string {
  const h = today();
  if (f === h) return "Hoy";
  if (f === addDays(h, -1)) return "Ayer";
  return (f.slice(0, 4) === h.slice(0, 4) ? DAY : DAY_WITH_YEAR).format(asDate(f));
}

export const shortDate = (f: string) => SHORT.format(asDate(f)).replaceAll(" de ", " ");
/** Day in Colombia of an instant in seconds. */
export const dayOf = (seconds: number) =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "America/Bogota" }).format(new Date(seconds * 1000));
const TIME = new Intl.DateTimeFormat("es-CO", { timeZone: "America/Bogota", hour: "numeric", minute: "2-digit" });
export const timeOf = (seconds: number) => TIME.format(new Date(seconds * 1000));
export const monthName = (f: string) => MONTH.format(asDate(f));
export const monthOnly = (f: string) => MONTH_ONLY.format(asDate(f));
const DAY_AND_MONTH = formatter({ day: "numeric", month: "long" });
export const dayAndMonth = (f: string) => DAY_AND_MONTH.format(asDate(f));
export const daysBetween = (from: string, to: string) => Math.round((asDate(to).getTime() - asDate(from).getTime()) / 86_400_000);

/** `hoy`, `mañana`, `en 5 días`, `hace 2 días`. */
export function relativeDay(date: string, today: string): string {
  const n = daysBetween(today, date);
  if (n === 0) return "hoy";
  if (n === 1) return "mañana";
  if (n === -1) return "ayer";
  return n > 0 ? `en ${n} días` : `hace ${-n} días`;
}
