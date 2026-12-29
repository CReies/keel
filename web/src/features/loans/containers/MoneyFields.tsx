import type { Currency } from "../../../api/types/shared/Currency";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { MovementPicker } from "../../transactions/containers/MovementPicker.tsx";
import { EXISTING, NONE, useMoney, type MoneyDraft } from "../facades/money.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Which account the money moved from or to, or which movement it already is. */
export function MoneyFields(p: {
  money: ReturnType<typeof useMoney>;
  label: string;
  currency: Currency;
  /** What the movement of the bank looks like. */
  kind: "income" | "expense";
  /** The answer when the money did not go through any account. */
  none?: string;
  /** Of the account or, if it is already recorded, of the movement. */
  error?: string | undefined;
  duplicated: boolean;
}) {
  const { draft, setDraft, options, place, existing } = p.money;
  const change = (c: Partial<MoneyDraft>) => setDraft({ ...draft, ...c });
  return (
    <>
      <Field label={p.label} error={existing ? undefined : p.error}>
        {(a) => (
          <select {...a} value={place} onChange={(e) => change({ place: e.target.value, repeated: false })}>
            {options.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
            <option value={EXISTING}>{tr("Ya está en mis movimientos")}</option>
            {p.none ? <option value={NONE}>{p.none}</option> : !options.length && <option value={NONE}>{tr("Elige…")}</option>}
          </select>
        )}
      </Field>
      {existing && <MovementPicker kind={p.kind} currency={p.currency} value={draft.movement?.id ?? ""} onChange={(movement) => change({ movement })} error={p.error} />}
      {!existing && (p.duplicated || draft.repeated) && (
        <label className="check">
          <input type="checkbox" checked={draft.repeated} onChange={(e) => change({ repeated: e.target.checked })} />
          {tr("Es otro movimiento distinto")}
        </label>
      )}
    </>
  );
}
