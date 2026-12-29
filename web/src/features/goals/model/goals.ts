import type { Currency } from "../../../api/types/shared/Currency";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalShare } from "../../../api/types/goals/GoalShare";
import type { Milestone } from "../../../api/types/goals/Milestone";
import type { Share } from "../../../api/types/goals/Share";
import { formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { format, parseAmount, pluralize, toInput, localNumber } from "../../../shared/lib/money/money.ts";
import { tr } from "../../../shared/language/tr.ts";

export const goalPath = (id: string) => `/objetivo?id=${id}`;

/** What is typed about an account. Empty: the goal takes nothing from it. */
export interface ShareDraft {
  by: Share["by"];
  text: string;
}

export function draftOfShare(s: Share | undefined): ShareDraft {
  if (!s) return { by: "amount", text: "" };
  return s.by === "amount" ? { by: "amount", text: toInput(s.amount) } : { by: "percent", text: formatDecimal(s.percent) };
}

/** What is wrong with what was typed, if anything. */
export function shareError(d: ShareDraft): string | undefined {
  if (readShare(d) !== undefined) return undefined;
  return d.by === "amount" ? tr("Ese monto no se puede leer.") : tr("Escribe un porcentaje hasta 100.");
}

/** `null` if it is empty and `undefined` if it cannot be read. */
export function readShare({ by, text }: ShareDraft): Share | null | undefined {
  const t = text.trim();
  if (!t || /^0+(,0*)?$/.test(t)) return null;
  if (by === "amount") {
    const amount = parseAmount(t);
    return amount && amount > 0 ? { by, amount } : undefined;
  }
  const m = /^(\d{1,3})(?:[.,](\d{1,4}))?$/.exec(t);
  if (!m || Number(m[1]) > 100 || (Number(m[1]) === 100 && Number(m[2] ?? 0) > 0)) return undefined;
  return { by, percent: `${m[1]}${m[2] ? `.${m[2]}` : ""}` };
}

/** What the accounts are asked for, or nothing if one cannot be read. */
export function readShares(drafts: Record<string, ShareDraft>): GoalShare[] | null {
  const all = Object.entries(drafts).map(([account_id, d]) => ({ account_id, share: readShare(d) }));
  if (all.some((x) => x.share === undefined)) return null;
  return all.flatMap(({ account_id, share }) => (share ? [{ account_id, share }] : []));
}

/** `2,5 meses`, `1 mes`. */
export function monthsText(tenths: number): string {
  const whole = Math.trunc(tenths / 10);
  return tenths % 10 ? tr("{value} meses", { value: localNumber(tenths / 10) }) : pluralize(whole, "mes", "meses");
}

/** How long the money lasts. Under a month, in days. `null` if it does not last a thing. */
export function lastsText(tenths: number): string | null {
  if (tenths <= 0) return null;
  return tenths < 10 ? tr("unos {value} días", { value: tenths * 3 }) : monthsText(tenths);
}

/** What a stage is called: its months or, without them, its amount. */
export const stageName = (m: Milestone, currency: Currency) => (m.months ? pluralize(m.months, "mes", "meses") : format(m.amount, currency));

/** The first stop still to be reached. */
export const nextStage = (g: Goal) => g.milestones.find((m) => !m.reached);

/** The amounts typed as stages, or nothing if one cannot be read or is not before the target. Empty ones are left out. */
export function readStages(texts: string[], target: number | null): number[] | null {
  const all = texts.filter((t) => t.trim()).map(parseAmount);
  return all.every((x): x is number => x !== null && x > 0 && (target === null || x < target)) ? all : null;
}

export const isDone = (g: Goal) => g.missing === 0;
