import type { AssetPrice } from "../../../api/types/investments/AssetPrice";
import type { ExchangeRate } from "../../../api/types/investments/ExchangeRate";
import type { OperationKind } from "../../../api/types/investments/OperationKind";
import type { Payout } from "../../../api/types/investments/Payout";
import { divide, formatDecimal, ONE, scaled, unscaled } from "../../../shared/lib/money/decimal.ts";
import { localNumber } from "../../../shared/lib/money/money.ts";
import { capitalize, currencyName, oneName, signOf } from "../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Units an amount buys at a price. */
export const unitsFor = (cents: number, price: string) => unscaled(divide(BigInt(cents) * ONE * ONE, scaled(price) * 100n));
/** Price of each unit, with two decimals: only informative. */
export const priceOf = (cents: number, units: string) => (scaled(units) ? Number(divide(BigInt(cents) * ONE, scaled(units))) : 0);

/** The last one known on a date, if it is close enough to be the one of a purchase. */
export function priceOn(prices: AssetPrice[], date: string): AssetPrice | undefined {
  return prices.find((p) => p.date <= date && Date.parse(date) - Date.parse(p.date) <= 7 * 86_400_000);
}

export const rateText = (r: ExchangeRate) => tr("{currency} a {price}", { currency: capitalize(oneName(r.currency)), price: `${signOf(mainCurrency())}\u00a0${formatDecimal(r.rate)}` });

/** `4,3 %` of what was put in. Empty if nothing was. */
export function percentText(gain: number, base: number): string {
  if (base <= 0) return "";
  const tenths = Math.round((gain * 1000) / base);
  return `${tenths < 0 ? "−" : ""}${localNumber(Math.abs(tenths) / 10, 1, 1)} %`;
}

export const PAYOUT_NAME: Record<Payout, string> = {
  maturity: tr("Al vencimiento"),
  monthly: tr("Cada mes"),
  quarterly: tr("Cada tres meses"),
  semiannual: tr("Cada seis meses"),
  annual: tr("Cada año"),
};

export const OPERATION_NAME: Record<"fund" | "stock", Record<OperationKind, string>> = {
  fund: { buy: tr("Aporte"), sell: tr("Retiro"), dividend: tr("Rendimiento") },
  stock: { buy: tr("Compra"), sell: tr("Venta"), dividend: tr("Dividendo") },
};

export const investmentPath = (id: string) => `/inversiones?id=${id}`;
export const cdtPath = (id: string) => `/cdt?id=${id}`;
export const assetPath = (id: string) => `/activo?id=${id}`;

export const inCurrency = currencyName;

/** Interest whose day arrived. */
export type DuePayment = { date: string; amount: number };
