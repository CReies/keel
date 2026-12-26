import type { Account } from "../../../api/types/Account";
import type { Currency } from "../../../api/types/Currency";
import { CURRENCY_NAME } from "../../../shared/lib/money.ts";
import { CurrencyField } from "../../../shared/ui/blocks/CurrencyField.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { NEW, placeOf, type PlaceDraft } from "../model/place.ts";

type Props = { accounts: Account[]; draft: PlaceDraft; onChange: (d: PlaceDraft) => void; error: string | undefined; foreign?: boolean };

export function PlaceFields({ accounts, draft, onChange, error, foreign = false }: Props) {
  const { options, chosen } = placeOf(accounts, draft);
  return (
    <>
      {options.length > 0 && (
        <Field label="Cuenta de inversión">
          {(a) => (
            <select {...a} value={chosen?.id ?? NEW} onChange={(e) => onChange({ ...draft, id: e.target.value })}>
              {options.map((o) => (
                <option key={o.id} value={o.id}>
                  {o.name}
                </option>
              ))}
              <option value={NEW}>Otra…</option>
            </select>
          )}
        </Field>
      )}
      {!chosen && (
        <Field label="Banco o plataforma" error={error} help="Keel le crea su cuenta de inversión.">
          {(a) => <input {...a} value={draft.name} maxLength={60} autoComplete="off" onChange={(e) => onChange({ ...draft, name: e.target.value })} />}
        </Field>
      )}
      {!chosen && foreign && <CurrencyField value={draft.currency} currencies={CURRENCIES} onChange={(currency) => onChange({ ...draft, currency })} />}
    </>
  );
}

const CURRENCIES = Object.keys(CURRENCY_NAME) as Currency[];
