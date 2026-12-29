import type { PastOccurrence } from "../../../../api/types/schedules/PastOccurrence";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { shortDate } from "../../../../shared/lib/dates.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { useResolve } from "../../facades/actions.ts";
import { OCCURRENCE_TEXT } from "../../model/schedules.ts";
import { tr } from "../../../../shared/language/tr.ts";

/** A date that already has an answer. */
export function HistoryRow({ schedule: s, occurrence: o }: { schedule: Schedule; occurrence: PastOccurrence }) {
  const { reopen, pending } = useResolve(s, o.date);
  return (
    <li>
      <span>
        <Day date={o.date} /> <span className="muted">{OCCURRENCE_TEXT[o.status]}</span>
      </span>
      {o.transaction_id && o.amount !== null && <Amount value={o.amount} currency={s.currency} />}
      {(o.status === "skipped" || o.status === "deleted") && (
        <button type="button" className="button quiet" disabled={pending} aria-label={tr("Volver a abrir {date}", { date: shortDate(o.date) })} onClick={reopen}>
          {tr("Volver a abrir")}
        </button>
      )}
    </li>
  );
}
