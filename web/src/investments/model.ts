import type { Account } from "../api/types/Account";
import type { AssetPrice } from "../api/types/AssetPrice";
import type { ExchangeRate } from "../api/types/ExchangeRate";
import type { OperationKind } from "../api/types/OperationKind";
import type { Payout } from "../api/types/Payout";
import { CURRENCY_NAME } from "../shared/money.ts";

/** Units, prices and rates travel as exact text, "2345.678912", and are never turned into decimals. */
const PLACES = 8;
const ONE = 10n ** BigInt(PLACES);

function scaled(text: string): bigint {
  const [integer = "0", fraction = ""] = text.split(".");
  return BigInt(integer + fraction.padEnd(PLACES, "0"));
}

function unscaled(v: bigint): string {
  const fraction = String(v % ONE).padStart(PLACES, "0").replace(/0+$/, "");
  return `${v / ONE}${fraction && `.${fraction}`}`;
}

const divide = (a: bigint, b: bigint) => (a * 2n + b) / (b * 2n);
const withSign = (cents: number, f: (v: bigint) => bigint) => (cents < 0 ? -Number(f(BigInt(-cents))) : Number(f(BigInt(cents))));

/** What was typed, "7.171,96", as the text the server understands. `null` if it cannot be read. */
export function parseDecimal(text: string): string | null {
  const m = /^(\d{1,10})(?:,(\d{0,8}))?$/.exec(text.replaceAll(".", ""));
  return m ? unscaled(scaled(`${m[1]}.${m[2] ?? ""}`)) : null;
}

/** For reading and for filling a field. */
export function formatDecimal(text: string): string {
  const [integer = "0", fraction] = text.split(".");
  return integer.replace(/\B(?=(\d{3})+$)/g, ".") + (fraction ? `,${fraction}` : "");
}

export const toPesos = (cents: number, rate: string) => withSign(cents, (v) => divide(v * scaled(rate), ONE));
export const fromPesos = (cents: number, rate: string) => withSign(cents, (v) => divide(v * ONE, scaled(rate)));

/** Units an amount buys at a price. */
export const unitsFor = (cents: number, price: string) => unscaled(divide(BigInt(cents) * ONE * ONE, scaled(price) * 100n));
/** Price of each unit, with two decimals: only informative. */
export const priceOf = (cents: number, units: string) => (scaled(units) ? Number(divide(BigInt(cents) * ONE, scaled(units))) : 0);

/** The last one known on a date, if it is close enough to be the one of a purchase. */
export function priceOn(prices: AssetPrice[], date: string): AssetPrice | undefined {
  return prices.find((p) => p.date <= date && Date.parse(date) - Date.parse(p.date) <= 7 * 86_400_000);
}

export const rateText = (r: ExchangeRate) => `${r.currency === "USD" ? "Dólar" : "Euro"} a $\u00a0${formatDecimal(r.rate)}`;

/** `4,3 %` of what was put in. Empty if nothing was. */
export function percentText(gain: number, base: number): string {
  if (base <= 0) return "";
  const tenths = Math.round((gain * 1000) / base);
  return `${tenths < 0 ? "−" : ""}${Math.trunc(Math.abs(tenths) / 10)},${Math.abs(tenths) % 10} %`;
}

export const PAYOUT_NAME: Record<Payout, string> = {
  maturity: "Al vencimiento",
  monthly: "Cada mes",
  quarterly: "Cada tres meses",
  semiannual: "Cada seis meses",
  annual: "Cada año",
};

export const OPERATION_NAME: Record<"fund" | "stock", Record<OperationKind, string>> = {
  fund: { buy: "Aporte", sell: "Retiro", dividend: "Rendimiento" },
  stock: { buy: "Compra", sell: "Venta", dividend: "Dividendo" },
};

export const investmentPath = (id: string) => `/inversiones?id=${id}`;
export const cdtPath = (id: string) => `/cdt?id=${id}`;
export const assetPath = (id: string) => `/activo?id=${id}`;

/** Where money can come from or arrive: not a card, another investment nor a loan. */
export const cashAccounts = (accounts: Account[], currency: Account["currency"]) =>
  accounts.filter((a) => !a.archived && a.currency === currency && a.kind !== "card" && a.kind !== "investment" && a.kind !== "loan");

export const inCurrency = (c: Account["currency"]) => CURRENCY_NAME[c].toLowerCase();
export const isPercent = (text: string) => /^\d{1,3}([.,]\d{1,4})?$/.test(text.trim());
