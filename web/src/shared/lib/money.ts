import type { Currency } from "../../api/types/Currency";

const SYMBOL: Record<Currency, string> = { COP: "$", USD: "US$", EUR: "€" };
export const CURRENCY_NAME: Record<Currency, string> = { COP: "Pesos", USD: "Dólares", EUR: "Euros" };
const MAX_CENTS = 9_007_199_254_740_991n;

const groupThousands = (integer: string) => integer.replace(/\B(?=(\d{3})+$)/g, ".");

/** Cents to text: `$ 1.250.000`. Cents show up only if there are any. */
export function format(cents: number, currency: Currency = "COP", signed = false): string {
  const v = Math.abs(cents);
  const rest = v % 100;
  const plus = signed && cents > 0 ? "+" : "";
  const sign = cents < 0 ? "\u2212" : plus;
  const decimals = rest ? `,${String(rest).padStart(2, "0")}` : "";
  return `${sign}${SYMBOL[currency]}\u00a0${groupThousands(String((v - rest) / 100))}${decimals}`;
}

const COMPACT = new Intl.NumberFormat("es-CO", { notation: "compact", maximumFractionDigits: 1 });
/** For the axis of a chart: `4,5 M`. */
export const compact = (cents: number) => COMPACT.format(cents / 100).replace("-", "\u2212");

const INTEGER = new Intl.NumberFormat("es-CO");
/** `1 movimiento`, `1.250 movimientos`. */
export const pluralize = (n: number, one: string, many = `${one}s`) => `${INTEGER.format(n)} ${n === 1 ? one : many}`;

/** Tidies what is being typed: groups thousands and leaves one comma with its decimals. */
export function formatInput(text: string, signed = false, places = 2): string {
  const sign = signed && /^\s*[-\u2212]/.test(text) ? "-" : "";
  const [integer = "", ...rest] = text.replace(/[^\d,]/g, "").split(",");
  const clean = integer.replace(/^0+(?=\d)/, "");
  const decimals = rest.length ? `,${rest.join("").slice(0, places)}` : "";
  return sign + groupThousands(clean || (decimals ? "0" : "")) + decimals;
}

/** A pasted amount may come with a decimal point: `1250.5` or `1,250.50`. */
export function parsePasted(text: string, places = 2): string {
  const t = text.trim();
  // Three decimals could be thousands: with more precision, only another length is clear.
  const decimal = places > 2 ? /^[^\d-]*-?[\d,]*\d\.(\d{1,2}|\d{4,8})$/ : /^[^\d-]*-?[\d,]*\d\.\d{1,2}$/;
  return decimal.test(t) ? t.replaceAll(",", "").replace(".", ",") : t;
}

/** Text to cents, without going through decimals. `null` if empty or out of range. */
export function parseAmount(text: string): number | null {
  const m = /^(-?)(\d+)(?:,(\d{0,2}))?$/.exec(text.replaceAll(".", ""));
  if (!m) return null;
  const v = BigInt(m[2]! + (m[3] ?? "").padEnd(2, "0"));
  return v > MAX_CENTS ? null : Number(m[1] ? -v : v) || 0;
}

/** Cents to the text shown in an editable field. */
export const toInput = (cents: number) =>
  formatInput(`${cents < 0 ? "-" : ""}${Math.trunc(Math.abs(cents) / 100)}${
    cents % 100 ? `,${String(Math.abs(cents) % 100).padStart(2, "0")}` : ""
  }`, true);
