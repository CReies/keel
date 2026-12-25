import type { Account } from "../api/types/Account";
import type { AssetPrice } from "../api/types/AssetPrice";
import type { ExchangeRate } from "../api/types/ExchangeRate";
import type { OperationKind } from "../api/types/OperationKind";
import type { Payout } from "../api/types/Payout";
import { divide, formatDecimal, ONE, scaled, unscaled } from "../shared/lib/decimal.ts";
import { CURRENCY_NAME } from "../shared/lib/money.ts";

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
