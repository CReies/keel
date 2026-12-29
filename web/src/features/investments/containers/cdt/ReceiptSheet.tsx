import { useState } from "react";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { Currency } from "../../../../api/types/shared/Currency";
import { newId } from "../../../../shared/lib/id.ts";
import { notify } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { cashAccounts } from "../../../accounts/model/accounts.ts";
import { useDeleteReceipt, useSaveReceipt } from "../../facades/cdts.ts";
import type { DuePayment } from "../../model/investments.ts";
import { ReceiptForm } from "../../ui/cdt/ReceiptForm.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { cdt: CdtView; currency: Currency; payment?: DuePayment; onClose: () => void };

/** Records an interest payment or the end of the CDT, with what really arrived. */
export function ReceiptSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={p.payment ? tr("Registrar intereses") : tr("Registrar el vencimiento")} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ cdt, currency, payment, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const [id] = useState(newId);
  const save = useSaveReceipt(cdt.id, payment?.date);
  const undo = useDeleteReceipt(cdt.id, payment?.date);
  const submit = ({ date, amount, to }: { date: string; amount: number; to: string }) =>
    // The row disappears once answered: the notice hangs from the promise, which outlives it.
    void save.mutateAsync({ date, amount, transaction_id: id, to_account_id: to || null }).then(
      () => {
        onClose();
        notify(payment ? tr("Intereses registrados") : `${cdt.name} terminado`, () => undo.mutateAsync(undefined).then(() => notify(tr("Deshecho"))));
      },
      () => {},
    );
  return <ReceiptForm cdt={cdt} currency={currency} payment={payment} options={cashAccounts(accounts, currency)} pending={save.isPending} error={save.error} onSubmit={submit} />;
}
