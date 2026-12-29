import { region } from "./region.ts";
import { locale } from "../language/current.ts";
import { tr } from "../language/tr.ts";

/** Dates as `YYYY-MM-DD` text, without a time zone. */
const formatter = (o: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat(locale, { timeZone: "UTC", ...o });
/** Russian adds "г." after the year, and its period would be doubled at the end of a sentence. */
const withYear = (o: Intl.DateTimeFormatOptions) => {
  const f = formatter({ ...o, year: "numeric" });
  return { format: (d: Date) => f.format(d).replace(/\sг\.$/, "") };
};
const DAY = formatter({ weekday: "long", day: "numeric", month: "long" });
const DAY_WITH_YEAR = withYear({ day: "numeric", month: "long" });
const SHORT = withYear({ day: "numeric", month: "short" });
const MONTH = withYear({ month: "long" });
const MONTH_ONLY = formatter({ month: "long" });

const asDate = (f: string) => new Date(`${f}T00:00:00Z`);
const asText = (d: Date) => d.toISOString().slice(0, 10);

/** Those that show an instant where the person lives. */
type Local = { zone: string; day: Intl.DateTimeFormat; time: Intl.DateTimeFormat };
const localIn = (zone: string, timeZone: string | undefined = zone): Local => ({
  zone,
  day: new Intl.DateTimeFormat("en-CA", { timeZone, year: "numeric", month: "2-digit", day: "2-digit" }),
  time: new Intl.DateTimeFormat(locale, { timeZone, hour: "numeric", minute: "2-digit" }),
});
let last: Local | undefined;
function local(): Local {
  const { zone } = region();
  if (last?.zone === zone) return last;
  try {
    last = localIn(zone);
  } catch {
    // An old browser does not know every zone: the one of the device is the closest.
    last = { ...localIn("UTC", Intl.DateTimeFormat().resolvedOptions().timeZone), zone };
  }
  return last;
}

export const today = () => local().day.format(new Date());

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
  if (f === h) return tr("Hoy");
  if (f === addDays(h, -1)) return tr("Ayer");
  return (f.slice(0, 4) === h.slice(0, 4) ? DAY : DAY_WITH_YEAR).format(asDate(f));
}

export const shortDate = (f: string) => SHORT.format(asDate(f)).replaceAll(" de ", " ");
/** Day of an instant in seconds, where the person lives. */
export const dayOf = (seconds: number) => local().day.format(new Date(seconds * 1000));
export const timeOf = (seconds: number) => local().time.format(new Date(seconds * 1000));
export const monthName = (f: string) => MONTH.format(asDate(f));
export const monthOnly = (f: string) => MONTH_ONLY.format(asDate(f));
const DAY_AND_MONTH = formatter({ day: "numeric", month: "long" });
export const dayAndMonth = (f: string) => DAY_AND_MONTH.format(asDate(f));
export const daysBetween = (from: string, to: string) => Math.round((asDate(to).getTime() - asDate(from).getTime()) / 86_400_000);

/** `hoy`, `mañana`, `en 5 días`, `hace 2 días`. */
export function relativeDay(date: string, today: string): string {
  const n = daysBetween(today, date);
  if (n === 0) return tr("hoy");
  if (n === 1) return tr("mañana");
  if (n === -1) return tr("ayer");
  return n > 0 ? tr("en {n} días", { n }) : tr("hace {n} días", { n: -n });
}
