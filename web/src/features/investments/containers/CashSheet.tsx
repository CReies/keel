import { useState } from "react";
import type { Currency } from "../../../api/types/Currency";
import { newId } from "../../../shared/lib/id.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useAdjustCash, useUndoAdjustment } from "../facades/cash.ts";
import { CashForm } from "../ui/CashForm.tsx";

type Props = { account: { id: string; cash: number; currency: Currency }; onClose: () => void };

/** The cash the platform shows: the difference is saved as an adjustment. */
export const CashSheet = ({ open, ...p }: Props & { open: boolean }) => (
  <Sheet title="Corregir el efectivo" open={open} onClose={p.onClose}>
    <Editor {...p} />
  </Sheet>
);

function Editor({ account, onClose }: Props) {
  const [id] = useState(newId);
  const save = useAdjustCash();
  const undo = useUndoAdjustment();
  function submit(difference: number) {
    if (!difference) return onClose();
    save.mutate(
      { id, account: account.id, difference },
      {
        onSuccess(t) {
          onClose();
          notify("Efectivo corregido", () => undo.mutateAsync(t).then(() => notify("Deshecho")));
        },
      },
    );
  }
  return <CashForm cash={account.cash} currency={account.currency} pending={save.isPending} error={save.error} onSubmit={submit} />;
}
