import { useCard } from "../../cards/facades/cards.ts";
import type { CardNature } from "../../../api/types/cards/CardNature";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { CHARGES, CHARGE_NAME, count, isDeferrable, natureOf, type CardDraft, type CardUse, type cardErrors } from "../model/card.ts";
import { tr } from "../../../shared/language/tr.ts";

type Props = { use: CardUse; draft: CardDraft; onChange: (d: CardDraft) => void; errors: ReturnType<typeof cardErrors> };

export function Installments({ use, draft: d, onChange, errors }: Props) {
  if (!isDeferrable(use, d) || use === "refund" || use === "payment") return null;
  const bears = (count(d.installments) ?? 1) > 1 || natureOf(use, d) === "advance";
  return (
    <div className="pair installments">
      <Field label={tr("Cuotas")} error={errors.installments}>
        {(a) => <input {...a} value={d.installments} inputMode="numeric" maxLength={3} autoComplete="off" onChange={(e) => onChange({ ...d, installments: e.target.value })} />}
      </Field>
      {bears && (
        <label className="check">
          <input type="checkbox" checked={d.withInterest} onChange={(e) => onChange({ ...d, withInterest: e.target.checked })} />
          {tr("Con interés")}
        </label>
      )}
    </div>
  );
}

export function CardExtras({ use, cardId, draft: d, onChange, errors }: Props & { cardId: string }) {
  const credits = use === "payment" || use === "refund";
  const { data } = useCard(credits ? cardId : undefined);
  const purchases = data?.detail?.purchases ?? [];
  if (credits) {
    const listed = purchases.some((p) => p.transaction_id === d.target);
    if (!purchases.length && !d.target) return null;
    return (
      <Field label={use === "refund" ? tr("Compra que devuelves") : tr("Lo que sobre del mínimo abona a")}>
        {(a) => (
          <select {...a} value={d.target} onChange={(e) => onChange({ ...d, target: e.target.value })}>
            <option value="">{use === "refund" ? tr("Sin elegir") : tr("Lo que decida el banco")}</option>
            {d.target && !listed && <option value={d.target}>{tr("La compra ya elegida")}</option>}
            {purchases.map((p) => (
              <option key={p.transaction_id} value={p.transaction_id}>
                {p.description || tr("Compra")}, {shortDate(p.date)}
              </option>
            ))}
          </select>
        )}
      </Field>
    );
  }
  return (
    <>
      {use === "expense" && (
        <Field label={tr("En la tarjeta es")}>
          {(a) => (
            <select {...a} value={natureOf(use, d)} onChange={(e) => onChange({ ...d, nature: e.target.value as CardNature })}>
              {CHARGES.map((n) => (
                <option key={n} value={n}>
                  {CHARGE_NAME[n]}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
      {isDeferrable(use, d) && (
        <Field label={tr("Tasa de esta compra, % EA")} help={tr("Vacía usa la de la tarjeta en esa fecha.")} error={errors.rate}>
          {(a) => <input {...a} value={d.rate} inputMode="decimal" autoComplete="off" onChange={(e) => onChange({ ...d, rate: e.target.value })} />}
        </Field>
      )}
    </>
  );
}
