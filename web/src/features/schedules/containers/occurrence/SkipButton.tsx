import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { shortDate } from "../../../../shared/lib/dates.ts";
import { useResolve } from "../../facades/actions.ts";
import { tr } from "../../../../shared/language/tr.ts";

export function SkipButton({ schedule, date, label = tr("Omitir") }: { schedule: Schedule; date: string; label?: string }) {
  const { resolve, pending } = useResolve(schedule, date);
  return (
    <button type="button" className="button quiet" disabled={pending} aria-label={`${label} ${schedule.name}, ${shortDate(date)}`} onClick={() => resolve({ action: "skip" })}>
      {label}
    </button>
  );
}
