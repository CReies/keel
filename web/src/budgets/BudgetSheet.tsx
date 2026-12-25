import { useState, type FormEvent } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { BudgetInput } from "../api/types/BudgetInput";
import type { BudgetMonth } from "../api/types/BudgetMonth";
import type { Currency } from "../api/types/Currency";
import { SheetFoot } from "../shared/ui/blocks/SheetFoot.tsx";
import { monthName } from "../shared/lib/dates.ts";
import { CURRENCY_NAME, format, parseAmount, toInput } from "../shared/lib/money.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../shared/ui/blocks/CategoryOptions.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { averageOf, type BudgetRow } from "./model.ts";

/** The budget that is edited, or none to add one. */
export type BudgetTarget = { line?: BudgetRow; currency?: Currency };
type Props = { target: BudgetTarget; month: string; budgets: BudgetMonth; onClose: () => void };

export function BudgetSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={p.target.line ? `Presupuesto de ${p.target.line.name}` : "Agregar presupuesto"} open={open} onClose={p.onClose}>
      <BudgetForm {...p} />
    </Sheet>
  );
}

function BudgetForm({ target: { line, currency: fixed }, month, budgets, onClose }: Props) {
  const { data: categories = [] } = useCategories();
  const { data: accounts = [] } = useAccounts();
  const [currency, setCurrency] = useState<Currency>(fixed ?? "COP");
  const [category, setCategory] = useState(line?.category_id ?? "");
  const [amount, setAmount] = useState(line ? toInput(line.limit) : "");
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: BudgetInput) => request<BudgetMonth>("PUT", "/budgets", d));
  const value = parseAmount(amount);
  const average = category ? averageOf(category, currency, budgets.averages, categories) : 0;
  const currencies = (Object.keys(CURRENCY_NAME) as Currency[]).filter((c) => c === "COP" || accounts.some((a) => a.currency === c && !a.archived));
  const send = (limit: number | null, notice: string) =>
    save.mutate(
      { category_id: category, currency, from: month, amount: limit },
      {
        onSuccess() {
          onClose();
          notify(notice);
        },
      },
    );

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (category && value) send(value, "Presupuesto guardado");
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {!line && (
        <Field label="Categoría" error={submitted && !category ? "Elige una categoría." : undefined}>
          {(a) => (
            <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="">Elige…</option>
              <CategoryOptions categories={categories} kind="expense" />
            </select>
          )}
        </Field>
      )}
      {!line && currencies.length > 1 && (
        <Field label="Moneda">
          {(a) => (
            <select {...a} value={currency} onChange={(e) => setCurrency(e.target.value as Currency)}>
              {currencies.map((c) => (
                <option key={c} value={c}>
                  {CURRENCY_NAME[c]}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
      <Field
        className="large"
        label="Al mes"
        error={submitted && !value ? "Escribe cuánto quieres gastar." : undefined}
        help={average > 0 ? `Gastas en promedio ${format(average, currency)} al mes.` : undefined}
      >
        {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <p className="muted">Vale desde {monthName(month)}. Los meses anteriores no cambian.</p>
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar presupuesto">
        {line && (
          <button type="button" className="button quiet" disabled={save.isPending} onClick={() => send(null, "Presupuesto quitado")}>
            Quitar desde {monthName(month)}
          </button>
        )}
      </SheetFoot>
    </form>
  );
}
