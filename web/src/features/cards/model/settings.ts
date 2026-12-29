import type { CardInput } from "../../../api/types/cards/CardInput";
import type { CardSettings } from "../../../api/types/cards/CardSettings";
import type { CardTerms } from "../../../api/types/cards/CardTerms";
import { parseRate, formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { newId } from "../../../shared/lib/id.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { DEFAULT_TERMS, sortRates, type RateKind } from "./cards.ts";
import { tr } from "../../../shared/language/tr.ts";

/** A rate while it is being written. */
export interface EditableRate {
  key: string;
  from: string;
  annual: string;
}
export type EditableRates = Record<RateKind, EditableRate[]>;

/** What is typed of a card. The rules of the bank are chosen, never wrong. */
export interface SettingsDraft {
  limit: string;
  last4: string;
  cutoff: string;
  rule: CardTerms["payment"]["rule"];
  payment: string;
  fee: string;
  alternative: string;
  bank: BankRules;
  rates: EditableRates;
}
export type BankRules = Omit<CardTerms, "cutoff_day" | "payment">;

export const KINDS: RateKind[] = ["purchase", "late", "advance"];

export function draftOfSettings(s: CardSettings | null): SettingsDraft {
  const of = (k: RateKind) => sortRates(s?.rates[k] ?? []).map((r) => ({ key: newId(), from: r.from, annual: formatDecimal(r.annual) }));
  const rates = { purchase: of("purchase"), advance: of("advance"), late: of("late") };
  if (!s) return { limit: "", last4: "", cutoff: "", rule: "day_of_month", payment: "", fee: "", alternative: "", bank: DEFAULT_TERMS, rates };
  const { terms: t } = s;
  return {
    limit: toInput(s.credit_limit),
    last4: s.last4,
    cutoff: String(t.cutoff_day),
    rule: t.payment.rule,
    payment: String(t.payment.value),
    fee: t.monthly_fee ? toInput(t.monthly_fee) : "",
    alternative: t.alternative_percent ? String(t.alternative_percent) : "",
    bank: { ...DEFAULT_TERMS, ...t },
    rates,
  };
}

const whole = (text: string, min: number, max: number) => {
  const n = /^\d{1,3}$/.test(text.trim()) ? Number(text) : NaN;
  return n >= min && n <= max ? n : null;
};

const valuesOf = (d: SettingsDraft) => ({
  limit: parseAmount(d.limit),
  cutoff: whole(d.cutoff, 1, 31),
  fee: d.fee ? parseAmount(d.fee) : 0,
  payment: whole(d.payment, 1, d.rule === "day_of_month" ? 31 : 60),
  alternative: d.alternative ? whole(d.alternative, 1, 100) : null,
});

export function settingsErrors(d: SettingsDraft) {
  const v = valuesOf(d);
  const payment = d.rule === "day_of_month" ? tr("Un día entre 1 y 31.") : tr("Entre 1 y 60 días.");
  return {
    limit: v.limit === null ? tr("Escribe el cupo.") : undefined,
    last4: /^(\d{4})?$/.test(d.last4) ? undefined : tr("Solo los últimos 4 dígitos."),
    cutoff: v.cutoff === null ? tr("Un día entre 1 y 31.") : undefined,
    payment: v.payment === null ? payment : undefined,
    fee: v.fee === null ? tr("Ese monto no se puede leer.") : undefined,
    alternative: d.alternative && v.alternative === null ? tr("Entre 1 y 100.") : undefined,
    rates: KINDS.some((k) => d.rates[k].some((r) => parseRate(r.annual) === null)) || undefined,
  };
}

/** Only without errors. */
export function settingsOf(d: SettingsDraft): Omit<CardInput, "version"> {
  const v = valuesOf(d);
  const dated = (k: RateKind) => sortRates(d.rates[k].map((r) => ({ from: r.from, annual: parseRate(r.annual)! })));
  return {
    credit_limit: v.limit!,
    last4: d.last4,
    terms: { ...d.bank, cutoff_day: v.cutoff!, payment: { rule: d.rule, value: v.payment! }, monthly_fee: v.fee!, alternative_percent: v.alternative },
    rates: { purchase: dated("purchase"), advance: dated("advance"), late: dated("late") },
  };
}
