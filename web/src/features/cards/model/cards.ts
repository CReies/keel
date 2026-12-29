import { listed } from "../../../shared/language/listed.ts";
import type { Breakdown } from "../../../api/types/cards/Breakdown";
import type { CardInput } from "../../../api/types/cards/CardInput";
import type { CardSummary } from "../../../api/types/cards/CardSummary";
import type { CardTerms } from "../../../api/types/cards/CardTerms";
import type { Currency } from "../../../api/types/shared/Currency";
import type { DatedRate } from "../../../api/types/shared/DatedRate";
import type { MissingRate } from "../../../api/types/cards/MissingRate";
import { tr } from "../../../shared/language/tr.ts";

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
  ["single", tr("Compras a 1 cuota")],
  ["installments", tr("Cuotas de este mes")],
  ["advances", tr("Avances")],
  ["interest", tr("Intereses corrientes")],
  ["late_interest", tr("Intereses de mora")],
  ["fees", tr("Cuota de manejo y cargos")],
  ["previous", tr("Sin pagar de cortes anteriores")],
];

/** The items that charge something, in reading order. They add up to the minimum. */
export function breakdownLines(b: Breakdown): { name: string; amount: number }[] {
  const lines = ITEMS.flatMap(([k, name]) => (b[k] ? [{ name, amount: b[k] }] : []));
  return b.credit ? [...lines, { name: tr("Saldo a favor"), amount: -b.credit }] : lines;
}

const MISSING: Record<MissingRate, string> = { purchase: tr("la tasa de compras"), late: tr("la tasa de mora") };

export function missingText(missing: MissingRate[]): string | null {
  if (!missing.length) return null;
  return tr("Falta {names}: esos intereses no están sumados.", { names: listed(missing.map((m) => MISSING[m])) });
}

/** `25.5` to `25,5 %`. */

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
export const RATE_NAME: Record<RateKind, string> = { purchase: tr("Tasa de compras"), advance: tr("Tasa de avances"), late: tr("Tasa de mora") };

export const sortRates = (list: DatedRate[]) => [...list].sort((a, b) => a.from.localeCompare(b.from));
