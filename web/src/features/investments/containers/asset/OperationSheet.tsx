import { useState } from "react";
import type { AssetDetail } from "../../../../api/types/investments/AssetDetail";
import type { OperationKind } from "../../../../api/types/investments/OperationKind";
import type { OperationView } from "../../../../api/types/investments/OperationView";
import { today } from "../../../../shared/lib/dates.ts";
import { newId } from "../../../../shared/lib/id.ts";
import { notify } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useDeleteOperation, useSaveOperation } from "../../facades/assets.ts";
import { useRates } from "../../facades/rates.ts";
import { OPERATION_NAME } from "../../model/investments.ts";
import { OperationForm } from "../../ui/asset/OperationForm.tsx";
import { mainCurrency } from "../../../../shared/lib/region.ts";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { detail: AssetDetail; operation?: OperationView | undefined; kind: OperationKind; onClose: () => void };

/** Records a purchase, a sale or a dividend, or corrects one. */
export function OperationSheet({ open, ...p }: Props & { open: boolean }) {
  const name = OPERATION_NAME[p.detail.asset.kind][p.kind].toLowerCase();
  return (
    <Sheet title={p.operation ? tr("Editar {name}", { name }) : tr("Registrar {name}", { name })} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ detail, operation: o, kind, onClose }: Props) {
  const { asset } = detail;
  const [id] = useState(() => o?.id ?? newId());
  const [date, setDate] = useState(o?.date ?? today());
  const { data: rates } = useRates(date, asset.currency !== mainCurrency());
  const save = useSaveOperation(asset.id);
  const remove = useDeleteOperation(asset.id);
  const name = OPERATION_NAME[asset.kind][kind];
  return (
    <OperationForm
      detail={detail}
      operation={o}
      kind={kind}
      date={date}
      onDate={setDate}
      rate={rates?.find((r) => r.currency === asset.currency)}
      pending={save.isPending}
      removing={remove.isPending}
      error={save.error ?? remove.error}
      onSubmit={(d) =>
        save.mutate(
          { ...d, id, version: o?.version ?? 0, date, kind },
          {
            onSuccess() {
              onClose();
              // It was just created: its version is the first one.
              notify(`${name}: guardado`, o ? undefined : () => remove.mutateAsync({ id, version: 1 }).then(() => notify(tr("Deshecho"))));
            },
          },
        )
      }
      onDelete={() =>
        o &&
        remove.mutate(o, {
          onSuccess() {
            onClose();
            notify(`${name}: eliminado`, () => save.mutateAsync({ ...o, version: 0 }).then(() => notify(tr("Recuperado"))));
          },
        })
      }
    />
  );
}
