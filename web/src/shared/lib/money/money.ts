import type { Currency } from "../../../api/types/shared/Currency";
import { hasCents, roundIn, signOf } from "./currencies.ts";
import { locale } from "../../language/current.ts";
import { plural } from "../../language/tr.ts";
import { mainCurrency, separators } from "../region.ts";

const MAX_CENTS = 9_007_199_254_740_991n;

export const groupThousands = (integer: string) => integer.replace(/\B(?=(\d{3})+$)/g, separators()[0]);

/** Cents to text: `$ 1.250.000`. Cents show up only if there are any. */
export function format(cents: number, currency: Currency = mainCurrency(), signed = false): string {
  const rounded = roundIn(cents, currency);
  const v = Math.abs(rounded);
  const rest = v % 100;
  const plus = signed && rounded > 0 ? "+" : "";
  const sign = rounded < 0 ? "\u2212" : plus;
  const decimals = rest ? `${separators()[1]}${String(rest).padStart(2, "0")}` : "";
  return `${sign}${signOf(currency)}\u00a0${groupThousands(String((v - rest) / 100))}${decimals}`;
}

/** A few decimals as they are read here: `4,5`. */
export const localNumber = (n: number, places = 1, least = 0) => {
  const [integer = "0", fraction] = new Intl.NumberFormat("en-US", { useGrouping: false, minimumFractionDigits: least, maximumFractionDigits: places }).format(n).split(".");
  return groupThousands(integer) + (fraction ? separators()[1] + fraction : "");
};

const COMPACT = new Intl.NumberFormat(locale, { notation: "compact", maximumFractionDigits: 1 });
/** For the axis of a chart: `4,5 M`. */
export const compact = (cents: number) =>
  COMPACT.formatToParts(cents / 100)
    .map((p) => ({ decimal: separators()[1], group: separators()[0], minusSign: "\u2212" })[p.type as string] ?? p.value)
    .join("");

/** `1 movimiento`, `1.250 movimientos`. */
export const pluralize = (n: number, one: string, many = `${one}s`) => `${groupThousands(String(n))} ${plural(n, one, many)}`;

/** Tidies what is being typed: groups thousands and leaves one separator with its decimals. */
export function formatInput(text: string, signed = false, places = 2): string {
  const [, decimal] = separators();
  const sign = signed && /^\s*[-\u2212]/.test(text) ? "-" : "";
  const [integer = "", ...rest] = text.replace(decimal === "," ? /[^\d,]/g : /[^\d.]/g, "").split(decimal);
  const clean = integer.replace(/^0+(?=\d)/, "");
  const decimals = rest.length && places ? decimal + rest.join("").slice(0, places) : "";
  return sign + groupThousands(clean || (decimals ? "0" : "")) + decimals;
}

/** A pasted amount may come with the other separator: `1250.5` or `1,250.50` where the comma is for the decimals. */
export function parsePasted(text: string, places = 2): string {
  const t = text.trim();
  const [other, own] = separators()[1] === "," ? [".", ","] : [",", "."];
  // Three decimals could be thousands: with more precision, only another length is clear.
  const decimals = places > 2 ? "(\\d{1,2}|\\d{4,8})" : "\\d{1,2}";
  const foreign = new RegExp(`^[^\\d-]*-?[\\d${own}]*\\d\\${other}${decimals}$`);
  return foreign.test(t) ? t.replaceAll(own, "").replace(other, own) : t;
}

/** What was typed without its thousands and with a point for the decimals. */
export function plainNumber(text: string): string {
  const [thousands, decimal] = separators();
  return text.replaceAll(thousands, "").replace(decimal, ".");
}

/** Text to cents, without going through decimals. `null` if empty or out of range. */
export function parseAmount(text: string): number | null {
  const m = /^(-?)(\d+)(?:\.(\d{0,2}))?$/.exec(plainNumber(text));
  if (!m) return null;
  const v = BigInt(m[2]! + (m[3] ?? "").padEnd(2, "0"));
  return v > MAX_CENTS ? null : Number(m[1] ? -v : v) || 0;
}

/** Cents to the text shown in an editable field. */
export const toInput = (cents: number) =>
  formatInput(`${cents < 0 ? "-" : ""}${Math.trunc(Math.abs(cents) / 100)}${
    cents % 100 ? `${separators()[1]}${String(Math.abs(cents) % 100).padStart(2, "0")}` : ""
  }`, true);

export const placesOf = (currency: Currency) => (hasCents(currency) ? 2 : 0);
