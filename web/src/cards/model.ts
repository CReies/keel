import type { Breakdown } from "../api/types/Breakdown";
import type { CardInput } from "../api/types/CardInput";
import type { CardSummary } from "../api/types/CardSummary";
import type { CardTerms } from "../api/types/CardTerms";
import type { Currency } from "../api/types/Currency";
import type { DatedRate } from "../api/types/DatedRate";
import type { MissingRate } from "../api/types/MissingRate";

export interface Totals {
  currency: Currency;
  /** Those whose limit is known. */
  ready: CardSummary[];
  pending: CardSummary[];
  limit: number;
  available: number;
  minimum: number;
  /** The first date something is due. */
  due: string | null;
  overdue: boolean;
}

/** The limits of every card added up, one group per currency. */
export function totalsOf(cards: CardSummary[]): Totals[] {
  return [...Map.groupBy(cards, (c) => c.currency)].map(([currency, list]) => {
    const ready = list.filter((c) => c.status);
    const add = (f: (s: NonNullable<CardSummary["status"]>) => number) => ready.reduce((a, c) => a + f(c.status!), 0);
    const dues = ready.flatMap((c) => (c.status!.due ? [c.status!.due] : [])).sort();
    return {
      currency,
      ready,
      pending: list.filter((c) => !c.status),
      limit: add((s) => s.credit_limit),
      available: add((s) => s.available),
      minimum: add((s) => s.minimum_pending),
      due: dues[0] ?? null,
      overdue: ready.some((c) => c.status!.overdue),
    };
  });
}

/** Whole percentage left. Never rounds up to 100 nor down to 0 if it is not so. */
export function percentLeft(available: number, limit: number): number {
  if (limit <= 0 || available <= 0) return 0;
  if (available >= limit) return 100;
  return Math.min(99, Math.max(1, Math.round((available / limit) * 100)));
}

export const LOW = 30;

const ITEMS: [keyof Breakdown, string][] = [
  ["single", "Compras a 1 cuota"],
  ["installments", "Cuotas de este mes"],
  ["advances", "Avances"],
  ["interest", "Intereses corrientes"],
  ["late_interest", "Intereses de mora"],
  ["fees", "Cuota de manejo y cargos"],
  ["previous", "Sin pagar de cortes anteriores"],
];

/** The items that charge something, in reading order. They add up to the minimum. */
export function breakdownLines(b: Breakdown): { name: string; amount: number }[] {
  const lines = ITEMS.flatMap(([k, name]) => (b[k] ? [{ name, amount: b[k] }] : []));
  return b.credit ? [...lines, { name: "Saldo a favor", amount: -b.credit }] : lines;
}

const MISSING: Record<MissingRate, string> = { purchase: "la tasa de compras", late: "la tasa de mora" };

export function missingText(missing: MissingRate[]): string | null {
  if (!missing.length) return null;
  return `Falta ${missing.map((m) => MISSING[m]).join(" y ")}: esos intereses no están sumados.`;
}

/** `25.5` to `25,5 %`. */
export const rateText = (annual: string) => `${annual.replace(".", ",")}\u00a0% EA`;

/** What is typed for a rate, as the API expects it. `null` if it is not a rate. */
export function parseRate(text: string): string | null {
  const t = text.trim().replace(/\s*%$/, "").replace(",", ".");
  return /^\d{1,3}(\.\d{1,4})?$/.test(t) ? t : null;
}

export const DEFAULT_TERMS: Omit<CardTerms, "cutoff_day" | "payment"> = {
  includes_cutoff_day: true,
  monthly_fee: 0,
  interest_method: "monthly",
  defers_first_interest: false,
  charges_payment_day: false,
  excess: "last_installments",
  truncates_installments: false,
  alternative_percent: null,
};

export type RateKind = keyof CardInput["rates"];
export const RATE_NAME: Record<RateKind, string> = { purchase: "Tasa de compras", advance: "Tasa de avances", late: "Tasa de mora" };

export const sortRates = (list: DatedRate[]) => [...list].sort((a, b) => a.from.localeCompare(b.from));
