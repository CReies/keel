import { useAccounts } from "../features/accounts/facades/accounts.ts";
import type { Currency } from "../api/types/Currency";
import type { Place } from "../api/types/Place";
import { newId } from "../shared/lib/id.ts";
import { CURRENCY_NAME } from "../shared/lib/money.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { cashAccounts } from "../features/accounts/model/accounts.ts";

const NEW = "new";

export interface PlaceDraft {
  id: string;
  newId: string;
  name: string;
  currency: Currency;
}

export const placeDraft = (account?: string): PlaceDraft => ({ id: account ?? "", newId: newId(), name: "", currency: "COP" });

/** The investment account chosen, the first one or a new one. */
export function usePlace(draft: PlaceDraft) {
  const { data: accounts = [] } = useAccounts();
  const options = accounts.filter((a) => a.kind === "investment" && !a.archived);
  const chosen = draft.id === NEW ? undefined : (options.find((a) => a.id === draft.id) ?? options[0]);
  const name = draft.name.trim();
  const taken = !chosen && accounts.some((a) => a.name.toLowerCase() === name.toLowerCase());
  const place: Place = chosen ? { account_id: chosen.id } : { account_id: draft.newId, name, currency: draft.currency };
  const error = chosen || name ? (taken ? "Ya hay una cuenta con ese nombre." : undefined) : "Escribe el banco o la plataforma.";
  return { options, chosen, place, error, currency: chosen?.currency ?? draft.currency };
}

export function PlaceFields({ draft, onChange, error, foreign = false }: { draft: PlaceDraft; onChange: (d: PlaceDraft) => void; error: string | undefined; foreign?: boolean }) {
  const { options, chosen } = usePlace(draft);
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
      {!chosen && foreign && (
        <Field label="Moneda">
          {(a) => (
            <select {...a} value={draft.currency} onChange={(e) => onChange({ ...draft, currency: e.target.value as Currency })}>
              {Object.entries(CURRENCY_NAME).map(([k, n]) => (
                <option key={k} value={k}>
                  {n}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
    </>
  );
}

/** Which account the money leaves from or arrives at. Empty: it is in the investment account. */
export function MoneyAccount({ label, stays, currency, value, onChange }: { label: string; stays: string; currency: Currency; value: string; onChange: (v: string) => void }) {
  const { data: accounts = [] } = useAccounts();
  return (
    <Field label={label}>
      {(a) => (
        <select {...a} value={value} onChange={(e) => onChange(e.target.value)}>
          {cashAccounts(accounts, currency).map((o) => (
            <option key={o.id} value={o.id}>
              {o.name}
            </option>
          ))}
          <option value="">{stays}</option>
        </select>
      )}
    </Field>
  );
}
