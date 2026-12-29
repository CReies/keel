import { useState } from "react";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalClosingInput } from "../../../api/types/goals/GoalClosingInput";
import { newId } from "../../../shared/lib/id.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { MovementPicker } from "../../transactions/containers/MovementPicker.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { useCloseGoal, useReopenGoal } from "../facades/goals.ts";
import { CloseForm } from "../ui/CloseForm.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { goal: Goal; onClose: () => void };

/** Ends a goal, with what was bought or without buying anything. */
export function CloseSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Terminar {name}", { name: p.goal.name })} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ goal: g, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const [id] = useState(newId);
  const { mutate, isPending, error } = useCloseGoal(g);
  const reopen = useReopenGoal(g);
  const close = (d: GoalClosingInput) =>
    mutate(d, {
      onSuccess() {
        onClose();
        notify(`${g.name} terminado`, () => reopen.mutateAsync(undefined).then(() => notify(tr("Objetivo abierto de nuevo"))));
      },
    });
  return (
    <CloseForm
      goal={g}
      purchaseId={id}
      accounts={accounts}
      categories={categories}
      pending={isPending}
      error={error}
      onSubmit={close}
      picker={(p) => <MovementPicker kind="expense" currency={g.currency} value={p.value} onChange={(m) => p.onChange(m.id)} cards error={p.error} />}
    />
  );
}
