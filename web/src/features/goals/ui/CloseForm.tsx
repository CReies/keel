import { useState, type FormEvent, type ReactNode } from "react";
import type { Account } from "../../../api/types/accounts/Account";
import type { Category } from "../../../api/types/categories/Category";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalClosingInput } from "../../../api/types/goals/GoalClosingInput";
import { today } from "../../../shared/lib/dates.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../../../shared/ui/blocks/CategoryOptions.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

const HOW = { new: tr("Registrar la compra"), existing: tr("Ya la registré"), none: tr("Sin compra") };
type How = keyof typeof HOW;

type Props = {
  goal: Goal;
  /** The purchase is born with it: sending it again does not repeat it. */
  purchaseId: string;
  accounts: Account[];
  categories: Category[];
  pending: boolean;
  error: unknown;
  onSubmit: (d: GoalClosingInput) => void;
  /** Chooses the purchase among what is already recorded. */
  picker: (p: { value: string; onChange: (id: string) => void; error: string | undefined }) => ReactNode;
};

export function CloseForm({ goal: g, purchaseId, accounts, categories, pending, error, onSubmit, picker }: Props) {
  const [how, setHow] = useState<How>("new");
  const [amount, setAmount] = useState(toInput(g.saved));
  const [date, setDate] = useState(today);
  const [chosen, setChosen] = useState<string>();
  const [category, setCategory] = useState("");
  const [movement, setMovement] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const payable = accounts.filter((a) => !a.archived && a.currency === g.currency && a.kind !== "loan" && a.kind !== "investment");
  const from = payable.find((a) => a.id === (chosen ?? g.places[0]?.account_id)) ?? payable[0];
  const value = parseAmount(amount);

  /** `undefined` if something is missing. */
  function purchase(): GoalClosingInput["purchase"] | undefined {
    if (how === "none") return null;
    if (how === "existing") return movement ? { source: "existing", transaction_id: movement } : undefined;
    if (!value || !from) return undefined;
    return {
      source: "new",
      transaction: {
        id: purchaseId, date, kind: "expense", account_id: from.id, to_account_id: null, amount: value, to_amount: null, category_id: category || null,
        description: g.name, note: "", tags: [], charges_gmf: from.charges_gmf,
      },
    };
  }

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    const bought = purchase();
    if (bought !== undefined) onSubmit({ date, purchase: bought });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={tr("¿Compraste algo con este ahorro?")}>
        {(a) => (
          <select {...a} value={how} onChange={(e) => setHow(e.target.value as How)}>
            {Object.entries(HOW).map(([k, n]) => (
              <option key={k} value={k}>
                {n}
              </option>
            ))}
          </select>
        )}
      </Field>
      {how === "existing" && picker({ value: movement, onChange: setMovement, error: submitted && !movement ? tr("Elige la compra.") : undefined })}
      {how === "new" && (
        <>
          <Field className="large" label={tr("Costó")} error={submitted && !value ? tr("Escribe cuánto costó.") : undefined}>
            {(a) => <AmountInput {...a} currency={g.currency} value={amount} onChange={setAmount} placeholder="0" />}
          </Field>
          <Field label={tr("Pagaste con")}>
            {(a) => (
              <select {...a} value={from?.id} onChange={(e) => setChosen(e.target.value)}>
                {payable.map((x) => (
                  <option key={x.id} value={x.id}>
                    {x.name}
                  </option>
                ))}
              </select>
            )}
          </Field>
          <Field label={tr("Categoría")}>
            {(a) => (
              <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                <option value="">{tr("Sin categoría")}</option>
                <CategoryOptions categories={categories.filter((c) => !c.system)} kind="expense" />
              </select>
            )}
          </Field>
        </>
      )}
      {how !== "existing" && <PastDate label={tr("Fecha")} value={date} onChange={setDate} />}
      <p className="muted">
        {rich("Los {amount} que tenía asignados quedan sin objetivo.", { amount: <Amount value={g.saved} currency={g.currency} /> })}
      </p>
      <SheetFoot error={error} pending={pending} label={tr("Terminar objetivo")} />
    </form>
  );
}
