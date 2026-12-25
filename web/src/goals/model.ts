import type { Goal } from "../api/types/Goal";
import type { GoalShare } from "../api/types/GoalShare";
import type { Share } from "../api/types/Share";
import { formatDecimal } from "../shared/lib/decimal.ts";
import { parseAmount, pluralize, toInput } from "../shared/lib/money.ts";

export const goalPath = (id: string) => `/objetivo?id=${id}`;

/** What is typed about an account. Empty: the goal takes nothing from it. */
export interface ShareDraft {
  by: Share["by"];
  text: string;
}

export const draftOfShare = (s: Share | undefined): ShareDraft =>
  !s ? { by: "amount", text: "" } : s.by === "amount" ? { by: "amount", text: toInput(s.amount) } : { by: "percent", text: formatDecimal(s.percent) };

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
  return tenths % 10 ? `${whole},${tenths % 10} meses` : pluralize(whole, "mes", "meses");
}

export const isDone = (g: Goal) => g.missing === 0;
