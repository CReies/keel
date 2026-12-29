import { useState } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalData } from "../../../api/types/goals/GoalData";
import { newId } from "../../../shared/lib/id.ts";
import { navigate } from "../../../shared/lib/route.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useChangeGoal, useCreateGoal, useGoals } from "../facades/goals.ts";
import { goalPath } from "../model/goals.ts";
import { GoalForm } from "../ui/GoalForm.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** Creates a goal or edits the one it receives. */
export function GoalSheet({ goal, open, onClose }: { goal?: Goal; open: boolean; onClose: () => void }) {
  return (
    <Sheet title={goal ? tr("Editar objetivo") : tr("Agregar objetivo")} open={open} onClose={onClose}>
      {goal ? <Edit goal={goal} onClose={onClose} /> : <Create onClose={onClose} />}
    </Sheet>
  );
}

function useSituation() {
  const { data: accounts = [] } = useAccounts();
  const { data: list } = useGoals();
  return { accounts, totals: list?.totals ?? [] };
}

function Create({ onClose }: { onClose: () => void }) {
  const [id] = useState(newId);
  const { mutate, isPending, error } = useCreateGoal();
  const save = (d: GoalData, currency: Currency) =>
    mutate(
      { ...d, id, currency },
      {
        onSuccess() {
          onClose();
          notify(tr("Objetivo guardado"));
          navigate(goalPath(id));
        },
      },
    );
  return <GoalForm {...useSituation()} pending={isPending} error={error} onSubmit={save} />;
}

function Edit({ goal, onClose }: { goal: Goal; onClose: () => void }) {
  const { mutate, isPending, error } = useChangeGoal(goal);
  const save = (d: GoalData) =>
    mutate(d, {
      onSuccess() {
        onClose();
        notify(tr("Objetivo guardado"));
      },
    });
  return <GoalForm goal={goal} {...useSituation()} pending={isPending} error={error} onSubmit={save} />;
}
