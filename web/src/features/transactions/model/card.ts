import type { CardDetail } from "../../../api/types/cards/CardDetail";
import type { CardNature } from "../../../api/types/cards/CardNature";
import { parseRate, formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What is typed about a transaction that touches a card. */
export interface CardDraft {
  nature: CardNature;
  installments: string;
  withInterest: boolean;
  rate: string;
  target: string;
}

export const draftOf = (c: CardDetail | null | undefined): CardDraft => ({
  nature: c?.nature ?? "purchase",
  installments: String(c?.installments ?? 1),
  // Deferring usually costs: it is the default as soon as there is more than one.
  withInterest: c && c.installments > 1 ? c.with_interest : true,
  rate: c?.annual_rate ? formatDecimal(c.annual_rate) : "",
  target: c?.target_id ?? "",
});

/** Which side of the card the transaction is on. */
export type CardUse = "expense" | "refund" | "payment" | "withdrawal" | null;

export const CHARGES = ["purchase", "advance", "fee", "interest", "late_interest"] as const;
export const CHARGE_NAME: Record<(typeof CHARGES)[number], string> = {
  purchase: tr("Una compra"),
  advance: tr("Un avance"),
  fee: tr("Cuota de manejo o cargo"),
  interest: tr("Intereses corrientes"),
  late_interest: tr("Intereses de mora"),
};
const isCharge = (n: CardNature): n is (typeof CHARGES)[number] => (CHARGES as readonly CardNature[]).includes(n);

export const natureOf = (use: CardUse, d: CardDraft): CardNature =>
  use === "payment" || use === "refund" ? use : use === "withdrawal" ? "advance" : isCharge(d.nature) ? d.nature : "purchase";

export const isDeferrable = (use: CardUse, d: CardDraft) => ["purchase", "advance"].includes(natureOf(use, d));

export const count = (text: string) => (/^\d{1,3}$/.test(text.trim()) && Number(text) >= 1 && Number(text) <= 120 ? Number(text) : null);

export function cardErrors(use: CardUse, d: CardDraft): { installments?: string | undefined; rate?: string | undefined } {
  if (!use || !isDeferrable(use, d)) return {};
  return {
    installments: count(d.installments) === null ? tr("Entre 1 y 120 cuotas.") : undefined,
    rate: d.rate.trim() && parseRate(d.rate) === null ? tr("Escribe un porcentaje, como {number}.", { number: formatDecimal("25.5") }) : undefined,
  };
}

/** What is sent. `previous` keeps what the bank said of a purchase in one installment. */
export function detailFor(use: CardUse, d: CardDraft, previous?: CardDetail | null): CardDetail | undefined {
  if (!use) return undefined;
  const nature = natureOf(use, d);
  const deferrable = isDeferrable(use, d);
  const installments = deferrable ? (count(d.installments) ?? 1) : 1;
  const single = previous?.installments === 1 && previous.nature === nature && previous.with_interest;
  const with_interest = deferrable && (installments > 1 || nature === "advance" ? d.withInterest : single);
  return {
    nature,
    installments,
    with_interest,
    annual_rate: with_interest ? parseRate(d.rate) : null,
    target_id: (use === "payment" || use === "refund") && d.target ? d.target : null,
  };
}
