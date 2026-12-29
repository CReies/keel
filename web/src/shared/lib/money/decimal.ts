import { groupThousands, plainNumber } from "./money.ts";
import { separators } from "../region.ts";

/** Units, prices and rates travel as exact text, "2345.678912", and are never turned into decimals. */
const PLACES = 8;
export const ONE = 10n ** BigInt(PLACES);

export function scaled(text: string): bigint {
  const [integer = "0", fraction = ""] = text.split(".");
  return BigInt(integer + fraction.padEnd(PLACES, "0"));
}

export function unscaled(v: bigint): string {
  const fraction = String(v % ONE).padStart(PLACES, "0").replace(/0+$/, "");
  return `${v / ONE}${fraction && `.${fraction}`}`;
}

export const divide = (a: bigint, b: bigint) => (a * 2n + b) / (b * 2n);
const withSign = (cents: number, f: (v: bigint) => bigint) => (cents < 0 ? -Number(f(BigInt(-cents))) : Number(f(BigInt(cents))));

/** What was typed, "7.171,96", as the text the server understands. `null` if it cannot be read. */
export function parseDecimal(text: string): string | null {
  const m = /^(\d{1,10})(?:\.(\d{0,8}))?$/.exec(plainNumber(text));
  return m ? unscaled(scaled(`${m[1]}.${m[2] ?? ""}`)) : null;
}

/** For reading and for filling a field. */
export function formatDecimal(text: string): string {
  const [integer = "0", fraction] = text.split(".");
  return groupThousands(integer) + (fraction ? separators()[1] + fraction : "");
}

export const toMain = (cents: number, rate: string) => withSign(cents, (v) => divide(v * scaled(rate), ONE));
export const fromMain = (cents: number, rate: string) => withSign(cents, (v) => divide(v * ONE, scaled(rate)));

export const isPercent = (text: string) => /^\d{1,3}([.,]\d{1,4})?$/.test(text.trim());

/** What is typed for a rate, as the API expects it. `null` if it is not a rate. */
export function parseRate(text: string): string | null {
  const t = text.trim().replace(/\s*%$/, "").replace(",", ".");
  return /^\d{1,3}(\.\d{1,4})?$/.test(t) ? t : null;
}
