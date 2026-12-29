import { useState } from "react";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import type { ScheduleData } from "../../../../api/types/schedules/ScheduleData";
import { newId } from "../../../../shared/lib/id.ts";
import { navigate } from "../../../../shared/lib/route.ts";
import { notify } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useCategories } from "../../../categories/facades/categories.ts";
import { useSuggestions } from "../../../transactions/facades/transactions.ts";
import { useChangeSchedule, useCreateSchedule } from "../../facades/schedules.ts";
import { schedulePath } from "../../model/schedules.ts";
import { ScheduleForm } from "../../ui/forms/ScheduleForm.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { schedule?: Schedule; onClose: () => void };

export function ScheduleSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={p.schedule ? tr("Editar programado") : tr("Programar")} open={open} onClose={p.onClose}>
      {p.schedule ? <Edit schedule={p.schedule} onClose={p.onClose} /> : <Create onClose={p.onClose} />}
    </Sheet>
  );
}

function useChoices() {
  const { data: accounts = [], isSuccess } = useAccounts();
  const { data: categories = [] } = useCategories();
  const { data: suggestions } = useSuggestions();
  return { accounts, accountsKnown: isSuccess, categories, suggested: suggestions?.account_id };
}

function Create({ onClose }: { onClose: () => void }) {
  const [id] = useState(newId);
  const { mutate, isPending, error } = useCreateSchedule();
  const save = (d: ScheduleData, amount: number) =>
    mutate(
      { ...d, amount, id },
      {
        onSuccess() {
          onClose();
          notify(`${d.name} programado`);
          navigate(schedulePath(id));
        },
      },
    );
  return <ScheduleForm {...useChoices()} pending={isPending} error={error} onSubmit={save} onLeave={onClose} />;
}

function Edit({ schedule, onClose }: { schedule: Schedule; onClose: () => void }) {
  const { mutate, isPending, error } = useChangeSchedule(schedule);
  const save = (d: ScheduleData) =>
    mutate(d, {
      onSuccess() {
        onClose();
        notify(tr("Programado guardado"));
      },
    });
  return <ScheduleForm schedule={schedule} {...useChoices()} pending={isPending} error={error} onSubmit={save} onLeave={onClose} />;
}
