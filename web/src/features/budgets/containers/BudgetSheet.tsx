import type { AverageExpense } from "../../../api/types/dashboard/AverageExpense";
import type { BudgetInput } from "../../../api/types/budgets/BudgetInput";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { useSetBudget } from "../facades/budgets.ts";
import { BudgetForm, type BudgetTarget } from "../ui/BudgetForm.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { target: BudgetTarget; month: string; averages: AverageExpense[]; onClose: () => void };

export function BudgetSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={p.target.line ? tr("Presupuesto de {name}", { name: p.target.line.name }) : tr("Agregar presupuesto")} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ onClose, ...p }: Props) {
  const { data: categories = [] } = useCategories();
  const { data: accounts = [] } = useAccounts();
  const { mutate, isPending, error } = useSetBudget();
  const save = (d: BudgetInput, notice: string) =>
    mutate(d, {
      onSuccess() {
        onClose();
        notify(notice);
      },
    });
  return <BudgetForm {...p} accounts={accounts} categories={categories} pending={isPending} error={error} onSubmit={save} />;
}
