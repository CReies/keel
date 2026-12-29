import type { Schedule } from "../../../api/types/schedules/Schedule";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { frequencyText, nextText, schedulePath } from "../model/schedules.ts";

export function ScheduleRow({ schedule: s }: { schedule: Schedule }) {
  return (
    <li className="agenda-row">
      <div>
        <Link href={schedulePath(s.id)}>{s.name}</Link>
        <p className="muted">
          {frequencyText(s.recurrence)}. {nextText(s)}
        </p>
      </div>
      <Amount value={s.amount} currency={s.currency} signed={s.kind === "income"} />
    </li>
  );
}
