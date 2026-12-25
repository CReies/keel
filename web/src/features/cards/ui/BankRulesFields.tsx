import { Field } from "../../../shared/ui/blocks/Field.tsx";
import type { BankRules, SettingsDraft } from "../model/settings.ts";
import { Rates } from "./Rates.tsx";

type Props = { draft: SettingsDraft; submitted: boolean; error: string | undefined; onChange: (c: Partial<SettingsDraft>) => void };
type Toggle = "includes_cutoff_day" | "defers_first_interest" | "charges_payment_day" | "truncates_installments";

/** What each bank does its own way. */
export function BankRulesFields({ draft, submitted, error, onChange }: Props) {
  const { bank } = draft;
  const setBank = (c: Partial<BankRules>) => onChange({ bank: { ...bank, ...c } });
  const toggle = (k: Toggle, text: string) => (
    <label className="check">
      <input type="checkbox" checked={bank[k]} onChange={(e) => setBank({ [k]: e.target.checked })} />
      {text}
    </label>
  );
  return (
    <details>
      <summary>Reglas del banco</summary>
      <div className="form">
        <Rates kind="advance" list={draft.rates.advance} submitted={submitted} onChange={(l) => onChange({ rates: { ...draft.rates, advance: l } })} />
        <Field label="Los intereses se cobran">
          {(a) => (
            <select {...a} value={bank.interest_method} onChange={(e) => setBank({ interest_method: e.target.value as BankRules["interest_method"] })}>
              <option value="monthly">Por mes completo</option>
              <option value="daily">Por cada día</option>
            </select>
          )}
        </Field>
        <Field label="Lo que pagues de más abona a">
          {(a) => (
            <select {...a} value={bank.excess} onChange={(e) => setBank({ excess: e.target.value as BankRules["excess"] })}>
              <option value="last_installments">Las últimas cuotas</option>
              <option value="oldest_purchase">La compra más antigua</option>
            </select>
          )}
        </Field>
        <Field label="Pago alternativo, % del mínimo" help="Lo que basta para no quedar en mora, si el banco lo ofrece." error={error}>
          {(a) => <input {...a} value={draft.alternative} inputMode="numeric" maxLength={3} autoComplete="off" onChange={(e) => onChange({ alternative: e.target.value })} />}
        </Field>
        <div>
          {toggle("includes_cutoff_day", "Lo comprado el día del corte entra en ese corte")}
          {toggle("defers_first_interest", "El primer interés se cobra en el segundo corte")}
          {toggle("charges_payment_day", "El día del pago también cobra interés")}
          {toggle("truncates_installments", "Las cuotas se cortan al centavo, sin redondear")}
        </div>
      </div>
    </details>
  );
}
