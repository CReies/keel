import type { CdtTerms } from "../../../api/types/investments/CdtTerms";
import type { CdtView } from "../../../api/types/investments/CdtView";
import type { Payout } from "../../../api/types/investments/Payout";
import { addDays, daysBetween } from "../../../shared/lib/dates.ts";
import { isPercent, formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { tr } from "../../../shared/language/tr.ts";

export type TermsMode = "add" | "edit" | "renew";

/** What is typed of a CDT, before it is a CDT. */
export interface TermsDraft {
  name: string;
  /** What the previous one gave, when it is renewed. */
  received: string;
  principal: string;
  annual: string;
  opened: string;
  maturity: string;
  dayCount: CdtTerms["day_count"];
  payout: Payout;
  withholding: string;
}

export function draftOfTerms(cdt: CdtView | undefined, renewing: boolean, now: string): TermsDraft {
  if (!cdt) return { name: "", received: "", principal: "", annual: "", opened: now, maturity: "", dayCount: "365", payout: "maturity", withholding: "4" };
  const { terms: t, name } = cdt;
  const received = toInput(cdt.at_maturity);
  const kept = { name, received, annual: formatDecimal(t.annual), dayCount: t.day_count, payout: t.payout, withholding: formatDecimal(t.withholding) };
  if (!renewing) return { ...kept, principal: toInput(t.principal), opened: t.opened, maturity: t.maturity };
  const opened = t.maturity < now ? t.maturity : now;
  return { ...kept, principal: received, opened, maturity: addDays(opened, daysBetween(t.opened, t.maturity)) };
}

export const daysOf = (d: TermsDraft) => (d.maturity ? daysBetween(d.opened, d.maturity) : 0);

export function termsErrors(d: TermsDraft, renewing: boolean) {
  const got = parseAmount(d.received);
  return {
    name: d.name.trim() ? undefined : tr("Escribe un nombre para reconocerlo."),
    capital: capitalError(parseAmount(d.principal), renewing ? got : null),
    annual: isPercent(d.annual) ? undefined : tr("Escribe la tasa, como {number}.", { number: formatDecimal("9.5") }),
    withholding: isPercent(d.withholding) ? undefined : tr("Escribe un porcentaje."),
    maturity: daysOf(d) > 0 ? undefined : tr("Debe ser después de la apertura."),
    received: !renewing || got ? undefined : tr("Escribe cuánto recibiste."),
  };
}

function capitalError(capital: number | null, got: number | null) {
  if (!capital || capital < 0) return tr("Escribe el capital.");
  return got && capital > got ? tr("No puede ser más de lo que recibiste.") : undefined;
}

export const termsOf = (d: TermsDraft): CdtTerms => ({
  principal: parseAmount(d.principal) ?? 0,
  annual: d.annual.trim(),
  opened: d.opened,
  maturity: d.maturity,
  day_count: d.dayCount,
  payout: d.payout,
  withholding: d.withholding.trim(),
});
