import type { CdtView } from "../../../../api/types/investments/CdtView";
import { navigate } from "../../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../../shared/lib/toasts.ts";
import { DeleteButton } from "../../../../shared/ui/blocks/DeleteButton.tsx";
import { useDeleteCdt, useDeleteReceipt } from "../../facades/cdts.ts";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { cdt: CdtView; back: string; onOpen: (sheet: "close" | "renew") => void };

/** What can be done with a CDT now. */
export function Actions({ cdt, back, onOpen }: Props) {
  const reopen = useDeleteReceipt(cdt.id);
  const remove = useDeleteCdt(cdt);
  const matured = cdt.status === "matured";
  const waiting = cdt.pending.length > 0;
  const { closing } = cdt;
  return (
    <div className="actions">
      {matured && (
        <>
          <button type="button" className="button strong" disabled={waiting} onClick={() => onOpen("close")}>
            {tr("Lo recibí")}
          </button>
          <button type="button" className="button" disabled={waiting} onClick={() => onOpen("renew")}>
            {tr("Lo renové")}
          </button>
        </>
      )}
      {cdt.status === "active" && (
        <button type="button" className="button" disabled={waiting} onClick={() => onOpen("close")}>
          {tr("Terminó antes")}
        </button>
      )}
      {closing && !closing.renewed_into && (
        <button
          type="button"
          className="button"
          disabled={reopen.isPending}
          onClick={() => reopen.mutate(undefined, { onError: notifyError, onSuccess: () => notify(tr("Cierre deshecho")) })}
        >
          {tr("Deshacer el cierre")}
        </button>
      )}
      {!closing?.renewed_into && (
        <DeleteButton
          name={cdt.name}
          pending={remove.isPending}
          onConfirm={() =>
            // The page is gone once it refreshes: this hangs from the promise, which outlives it.
            void remove.mutateAsync(undefined).then(() => {
              navigate(back, { replace: true });
              notify(`${cdt.name} eliminado`);
            }, notifyError)
          }
        />
      )}
    </div>
  );
}
