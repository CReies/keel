import { useState, type FormEvent } from "react";
import type { Account } from "../../../api/types/accounts/Account";
import type { AverageExpense } from "../../../api/types/dashboard/AverageExpense";
import type { BudgetInput } from "../../../api/types/budgets/BudgetInput";
import type { Category } from "../../../api/types/categories/Category";
import type { Currency } from "../../../api/types/shared/Currency";
import { monthName } from "../../../shared/lib/dates.ts";
import { format, parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../../../shared/ui/blocks/CategoryOptions.tsx";
import { CurrencyField } from "../../../shared/ui/blocks/CurrencyField.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { currenciesIn } from "../../accounts/model/accounts.ts";
import { averageOf, type BudgetRow } from "../model/budgets.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

/** The budget that is edited, or none to add one. */
export type BudgetTarget = { line?: BudgetRow; currency?: Currency };

type Props = {
  target: BudgetTarget;
  month: string;
  averages: AverageExpense[];
  accounts: Account[];
  categories: Category[];
  pending: boolean;
  error: unknown;
  /** With what to say once it is saved. */
  onSubmit: (d: BudgetInput, notice: string) => void;
};

export function BudgetForm({ target: { line, currency: fixed }, month, averages, accounts, categories, pending, error, onSubmit }: Props) {
  const [currency, setCurrency] = useState<Currency>(fixed ?? mainCurrency());
  const [category, setCategory] = useState(line?.category_id ?? "");
  const [amount, setAmount] = useState(line ? toInput(line.limit) : "");
  const [submitted, setSubmitted] = useState(false);
  const value = parseAmount(amount);
  const average = category ? averageOf(category, currency, averages, categories) : 0;
  const send = (limit: number | null, notice: string) => onSubmit({ category_id: category, currency, from: month, amount: limit }, notice);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (category && value) send(value, tr("Presupuesto guardado"));
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {!line && (
        <Field label={tr("Categoría")} error={submitted && !category ? tr("Elige una categoría.") : undefined}>
          {(a) => (
            <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="">{tr("Elige…")}</option>
              <CategoryOptions categories={categories} kind="expense" />
            </select>
          )}
        </Field>
      )}
      {!line && <CurrencyField value={currency} currencies={currenciesIn(accounts, currency)} onChange={setCurrency} />}
      <Field
        className="large"
        label={tr("Al mes")}
        error={submitted && !value ? tr("Escribe cuánto quieres gastar.") : undefined}
        help={average > 0 ? tr("Gastas en promedio {amount} al mes.", { amount: format(average, currency) }) : undefined}
      >
        {(a) => <AmountInput {...a} currency={currency} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <p className="muted">{tr("Vale desde {month}. Los meses anteriores no cambian.", { month: monthName(month) })}</p>
      <SheetFoot error={error} pending={pending} label={tr("Guardar presupuesto")}>
        {line && (
          <button type="button" className="button quiet" disabled={pending} onClick={() => send(null, tr("Presupuesto quitado"))}>
            {tr("Quitar desde {month}", { month: monthName(month) })}
          </button>
        )}
      </SheetFoot>
    </form>
  );
}
