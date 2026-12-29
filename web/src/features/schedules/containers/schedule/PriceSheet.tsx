import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { notify } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useSetPrice } from "../../facades/schedules.ts";
import { PriceForm } from "../../ui/forms/PriceForm.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { schedule: Schedule; onClose: () => void };

export function PriceSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Cambiar el monto")} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ schedule, onClose }: Props) {
  const { mutate, isPending, error } = useSetPrice(schedule);
  const save = (d: { amount: number; from: string }) =>
    mutate(d, {
      onSuccess() {
        onClose();
        notify(tr("Monto cambiado"));
      },
    });
  return <PriceForm schedule={schedule} pending={isPending} error={error} onSubmit={save} />;
}
