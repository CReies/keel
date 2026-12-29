import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { Currency } from "../../../../api/types/shared/Currency";
import type { ReceivedInterest } from "../../../../api/types/investments/ReceivedInterest";
import { shortDate } from "../../../../shared/lib/dates.ts";
import { notify, notifyError } from "../../../../shared/lib/toasts.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { useDeleteReceipt } from "../../facades/cdts.ts";
import { tr } from "../../../../shared/language/tr.ts";

/** An interest payment that arrived. */
export function Received({ cdt, received: r, currency }: { cdt: CdtView; received: ReceivedInterest; currency: Currency }) {
  const forget = useDeleteReceipt(cdt.id, r.date);
  return (
    <li>
      <Day date={r.received_on} />
      <Amount value={r.amount} currency={currency} />
      {!cdt.closing && (
        <button
          type="button"
          className="button quiet"
          disabled={forget.isPending}
          aria-label={tr("Quitar los intereses del {date}", { date: shortDate(r.date) })}
          onClick={() => forget.mutate(undefined, { onError: notifyError, onSuccess: () => notify(tr("Intereses quitados")) })}
        >
          {tr("Quitar")}
        </button>
      )}
    </li>
  );
}
