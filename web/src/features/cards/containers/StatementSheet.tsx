import type { Bill } from "../../../api/types/cards/Bill";
import type { Currency } from "../../../api/types/shared/Currency";
import type { RealStatement } from "../../../api/types/cards/RealStatement";
import type { StatementInput } from "../../../api/types/cards/StatementInput";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useSaveStatement } from "../facades/cards.ts";
import { StatementForm } from "../ui/StatementForm.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { id: string; currency: Currency; bill: Bill; real: RealStatement | null; onClose: () => void };

/** What the bank charged in a cutoff, typed by hand. It rules over what Keel calculates. */
export function StatementSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={tr("Valores del extracto")} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ id, currency, bill, real, onClose }: Props) {
  const { mutate, isPending, error } = useSaveStatement(id);
  const save = (d: StatementInput & { cutoff: string }) =>
    mutate(d, {
      onSuccess() {
        onClose();
        notify(tr("Valores del extracto guardados"));
      },
    });
  return <StatementForm currency={currency} bill={bill} real={real} pending={isPending} error={error} onSubmit={save} />;
}
