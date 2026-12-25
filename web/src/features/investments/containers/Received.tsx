import type { CdtView } from "../../../api/types/CdtView";
import type { Currency } from "../../../api/types/Currency";
import type { ReceivedInterest } from "../../../api/types/ReceivedInterest";
import { shortDate } from "../../../shared/lib/dates.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { useDeleteReceipt } from "../facades/cdts.ts";

/** An interest payment that arrived. */
export function Received({ cdt, received: r, currency }: { cdt: CdtView; received: ReceivedInterest; currency: Currency }) {
  const forget = useDeleteReceipt(cdt.id, r.date);
  return (
    <li>
      <span>{shortDate(r.received_on)}</span>
      <Amount value={r.amount} currency={currency} />
      {!cdt.closing && (
        <button
          type="button"
          className="button quiet"
          disabled={forget.isPending}
          aria-label={`Quitar los intereses del ${shortDate(r.date)}`}
          onClick={() => forget.mutate(undefined, { onError: notifyError, onSuccess: () => notify("Intereses quitados") })}
        >
          Quitar
        </button>
      )}
    </li>
  );
}
