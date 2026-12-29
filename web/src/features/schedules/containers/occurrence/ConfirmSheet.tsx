import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useResolve } from "../../facades/actions.ts";
import type { OpenDate } from "../../model/schedules.ts";
import { ConfirmForm } from "../../ui/forms/ConfirmForm.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { schedule: Schedule; occurrence: OpenDate; onClose: () => void };

/** Records one date, with the amount and the day it really had. */
export function ConfirmSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Registrar {name}", { name: p.schedule.name })} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ schedule, occurrence, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const { resolve, pending, error } = useResolve(schedule, occurrence.date);
  return <ConfirmForm schedule={schedule} occurrence={occurrence} accounts={accounts} pending={pending} error={error} onSubmit={(r) => resolve(r, onClose)} />;
}
