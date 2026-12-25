import { useState } from "react";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import type { Currency } from "../api/types/Currency";
import type { LoanMoney } from "../api/types/LoanMoney";
import type { Transaction } from "../api/types/Transaction";
import { cashAccounts } from "../features/accounts/model/accounts.ts";
import { newId } from "../shared/lib/id.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { MovementPicker } from "../transactions/MovementPicker.tsx";

const EXISTING = "existing";
const NONE = "none";

export interface MoneyDraft {
  id: string;
  /** An account, or one of the other two answers. */
  place: string | undefined;
  movement: Transaction | undefined;
  repeated: boolean;
}

export function useMoney(currency: Currency) {
  const { data: accounts = [] } = useAccounts();
  const [draft, setDraft] = useState<MoneyDraft>(() => ({ id: newId(), place: undefined, movement: undefined, repeated: false }));
  const options = cashAccounts(accounts, currency);
  const other = draft.place === EXISTING || draft.place === NONE;
  const account = other ? undefined : (options.find((a) => a.id === draft.place) ?? options[0]);
  const existing = draft.place === EXISTING;
  const money: LoanMoney | null = existing
    ? draft.movement
      ? { source: "existing", transaction_id: draft.movement.id }
      : null
    : account
      ? { source: "new", transaction_id: draft.id, account_id: account.id, charges_gmf: account.charges_gmf, repeated: draft.repeated }
      : null;
  return { draft, setDraft, options, place: account?.id ?? draft.place ?? NONE, existing, money, incomplete: existing && !draft.movement };
}

/** Which account the money moved from or to, or which movement it already is. */
export function MoneyFields(p: {
  money: ReturnType<typeof useMoney>;
  label: string;
  currency: Currency;
  /** What the movement of the bank looks like. */
  kind: "income" | "expense";
  /** The answer when the money did not go through any account. */
  none?: string;
  error?: string | undefined;
  duplicated: boolean;
}) {
  const { draft, setDraft, options, place, existing } = p.money;
  const change = (c: Partial<MoneyDraft>) => setDraft({ ...draft, ...c });
  return (
    <>
      <Field label={p.label}>
        {(a) => (
          <select {...a} value={place} onChange={(e) => change({ place: e.target.value, repeated: false })}>
            {options.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
            <option value={EXISTING}>Ya está en mis movimientos</option>
            {p.none ? <option value={NONE}>{p.none}</option> : !options.length && <option value={NONE}>Elige…</option>}
          </select>
        )}
      </Field>
      {existing && <MovementPicker kind={p.kind} currency={p.currency} value={draft.movement?.id ?? ""} onChange={(movement) => change({ movement })} error={p.error} />}
      {!existing && (p.duplicated || draft.repeated) && (
        <label className="check">
          <input type="checkbox" checked={draft.repeated} onChange={(e) => change({ repeated: e.target.checked })} />
          Es otro movimiento distinto
        </label>
      )}
    </>
  );
}
