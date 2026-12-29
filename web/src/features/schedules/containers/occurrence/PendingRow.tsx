import type { PendingOccurrence } from "../../../../api/types/schedules/PendingOccurrence";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { relativeDay, today } from "../../../../shared/lib/dates.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { ISSUE_TEXT, schedulePath } from "../../model/schedules.ts";
import { ConfirmButton } from "./ConfirmButton.tsx";
import { SkipButton } from "./SkipButton.tsx";

/** A date that arrived and waits for an answer. */
export function PendingRow({ schedule: s, occurrence: o, linked = true }: { schedule: Schedule; occurrence: PendingOccurrence; linked?: boolean }) {
  return (
    <li className="agenda-row">
      <div>
        {linked ? <Link href={schedulePath(s.id)}>{s.name}</Link> : <Day date={o.date} />}
        <p className="muted">
          {linked && (
            <>
              <Day date={o.date} />,{" "}
            </>
          )}
          {relativeDay(o.date, today())}
        </p>
        {o.issue && <p className="muted">{ISSUE_TEXT[o.issue]}</p>}
      </div>
      <Amount value={o.amount} currency={s.currency} signed={s.kind === "income"} />
      <div className="row-actions">
        <ConfirmButton schedule={s} occurrence={o} />
        <SkipButton schedule={s} date={o.date} />
      </div>
    </li>
  );
}
