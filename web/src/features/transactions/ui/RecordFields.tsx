import { type ReactNode } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import { format, toInput } from "../../../shared/lib/money/money.ts";
import { newId } from "../../../shared/lib/id.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { tr } from "../../../shared/language/tr.ts";

function leftText(cents: number, currency: Currency) {
  if (!cents) return tr("Las partes suman el total.");
  const amount = format(Math.abs(cents), currency);
  return cents > 0 ? tr("Faltan {amount} por repartir.", { amount }) : tr("Sobran {amount} por repartir.", { amount });
}

/** The main amount needs an outside reference to receive focus on opening. */
export function AmountEntry({ inputRef, ...p }: React.ComponentProps<typeof AmountInput> & { inputRef: React.RefObject<HTMLInputElement | null> }) {
  return (
    <span
      className="amount-box"
      ref={(n) => {
        inputRef.current = n?.querySelector("input") ?? null;
      }}
    >
      <AmountInput {...p} />
    </span>
  );
}

export interface EditableSplit {
  key: string;
  category: string;
  amount: string;
}

export function Splits({ currency, splits, onChange, remaining, error, options }: {
  currency: Currency;
  splits: EditableSplit[];
  onChange: (p: EditableSplit[]) => void;
  remaining: number;
  error: string | undefined;
  options: ReactNode;
}) {
  const update = (i: number, c: Partial<EditableSplit>) => onChange(splits.map((p, j) => (i === j ? { ...p, ...c } : p)));
  // With a single part there is no split anymore.
  const remove = (i: number) => onChange(splits.length > 2 ? splits.filter((_, j) => j !== i) : []);
  return (
    <fieldset className="splits">
      <legend>{tr("Partes")}</legend>
      {splits.map((p, i) => (
        <div key={p.key} className="split">
          <select aria-label={tr("Categoría de la parte {value}", { value: i + 1 })} value={p.category} onChange={(e) => update(i, { category: e.target.value })}>
            <option value="">{tr("Sin categoría")}</option>
            {options}
          </select>
          <AmountInput currency={currency} aria-label={tr("Monto de la parte {value}", { value: i + 1 })} value={p.amount} onChange={(amount) => update(i, { amount })} signed placeholder="0" />
          <button type="button" className="button quiet" aria-label={tr("Quitar la parte {value}", { value: i + 1 })} onClick={() => remove(i)}>
            {tr("Quitar")}
          </button>
        </div>
      ))}
      <p className={error ? "error" : "help"} role="status">
        {error ?? leftText(remaining, currency)}
      </p>
      <button type="button" className="button" onClick={() => onChange([...splits, { key: newId(), category: "", amount: remaining > 0 ? toInput(remaining) : "" }])}>
        {tr("Agregar parte")}
      </button>
    </fieldset>
  );
}

export function DateField({ value, onChange, notice }: { value: string; onChange: (v: string) => void; notice: string | undefined }) {
  return (
    <Field label={tr("Fecha")} help={notice}>
      {(a) => <input {...a} type="date" required min="1990-01-01" max="2100-12-31" value={value} onChange={(e) => e.target.value && onChange(e.target.value)} />}
    </Field>
  );
}
