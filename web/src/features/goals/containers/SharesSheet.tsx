import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalAccount } from "../../../api/types/goals/GoalAccount";
import type { GoalShare } from "../../../api/types/goals/GoalShare";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useShareOut } from "../facades/goals.ts";
import { SharesForm } from "../ui/SharesForm.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { goal: Goal; accounts: GoalAccount[]; onClose: () => void };

/** Which part of each account is for the goal. */
export function SharesSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Dinero del objetivo")} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ goal, accounts, onClose }: Props) {
  const { mutate, isPending, error } = useShareOut(goal);
  const save = (shares: GoalShare[]) =>
    mutate(shares, {
      onSuccess() {
        onClose();
        notify(tr("Reparto guardado"));
      },
    });
  return <SharesForm goal={goal} accounts={accounts} pending={isPending} error={error} onSubmit={save} />;
}
