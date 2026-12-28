import type { Currency } from "../../../api/types/Currency";
import type { Account } from "../../../api/types/Account";
import { CurrencyField } from "../../../shared/ui/blocks/CurrencyField.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { NEW, placeOf, type PlaceDraft } from "../model/place.ts";

type Props = {
  accounts: Account[];
  draft: PlaceDraft;
  onChange: (d: PlaceDraft) => void;
  error: string | undefined;
  /** Those a new one can be in. Without them, it is in the main one. */
  currencies?: Currency[];
};

export function PlaceFields({ accounts, draft, onChange, error, currencies }: Props) {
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
      {!chosen && currencies && <CurrencyField value={draft.currency} currencies={currencies} onChange={(currency) => onChange({ ...draft, currency })} />}
    </>
  );
}
