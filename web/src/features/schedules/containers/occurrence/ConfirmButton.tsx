import { useState } from "react";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { shortDate } from "../../../../shared/lib/dates.ts";
import type { OpenDate } from "../../model/schedules.ts";
import { ConfirmSheet } from "./ConfirmSheet.tsx";
import { tr } from "../../../../shared/language/tr.ts";

export function ConfirmButton({ schedule, occurrence, label = tr("Confirmar") }: { schedule: Schedule; occurrence: OpenDate; label?: string }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" className="button" aria-label={`${label} ${schedule.name}, ${shortDate(occurrence.date)}`} onClick={() => setOpen(true)}>
        {label}
      </button>
      <ConfirmSheet schedule={schedule} occurrence={occurrence} open={open} onClose={() => setOpen(false)} />
    </>
  );
}
