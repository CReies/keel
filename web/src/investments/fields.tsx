import type { ReactNode } from "react";
import { messageOf } from "../api/client.ts";
import { useAccounts } from "../api/queries.ts";
import type { Currency } from "../api/types/Currency";
import type { Place } from "../api/types/Place";
import { today } from "../shared/dates.ts";
import { newId } from "../shared/id.ts";
import { CURRENCY_NAME } from "../shared/money.ts";
import { AmountInput, Field } from "../shared/ui.tsx";
import { cashAccounts } from "./model.ts";

/** A day that already happened. */
export function PastDate({ label, value, onChange, help }: { label: string; value: string; onChange: (v: string) => void; help?: string | undefined }) {
  return (
    <Field label={label} help={help}>
      {(a) => <input {...a} type="date" min="1990-01-01" max={today()} value={value} onChange={(e) => e.target.value && onChange(e.target.value)} />}
    </Field>
  );
}

export function DecimalField(p: { label: string; value: string; onChange: (v: string) => void; error?: string | undefined; help?: string | undefined }) {
  return (
    <Field label={p.label} error={p.error} help={p.help}>
      {(a) => <AmountInput {...a} value={p.value} onChange={p.onChange} places={8} placeholder="0" />}
    </Field>
  );
}

export function SheetFoot({ error, pending, label, children }: { error: unknown; pending: boolean; label: string; children?: ReactNode }) {
  return (
    <footer className="sheet-foot">
      {Boolean(error) && (
        <p className="error" role="alert">
          {messageOf(error)}
        </p>
      )}
      <button className="button strong" disabled={pending}>
        {pending ? "Guardando…" : label}
      </button>
      {children}
    </footer>
  );
}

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
