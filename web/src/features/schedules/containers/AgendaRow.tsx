import type { ReactNode } from "react";
import type { CalendarItem } from "../../../api/types/schedules/CalendarItem";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import { today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { isOverdueCard, itemPath, notesOf } from "../model/schedules.ts";
import { ConfirmButton } from "./occurrence/ConfirmButton.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** Something to pay or receive on a date. */
type Props = { item: CalendarItem; schedule: Schedule | undefined; showDate?: boolean; mark?: ReactNode };

export function AgendaRow({ item: i, schedule, showDate = false, mark }: Props) {
  const { data: accounts = [] } = useAccounts();
  const now = today();
  const card = accounts.find((a) => a.id === schedule?.account_id)?.name ?? tr("la tarjeta");
  const occurrence = i.status === "due" && schedule?.pending.find((o) => o.date === i.date);
  return (
    <li className="agenda-row">
      <div>
        {mark}
        <Link href={itemPath(i)}>{i.name}</Link>
        <p className={isOverdueCard(i, now) ? "error" : "muted"}>{notesOf(i, now, { showDate, card })}</p>
      </div>
      <Amount value={i.amount} currency={i.currency} signed={i.flow === "receive"} />
      {schedule && occurrence && (
        <div className="row-actions">
          <ConfirmButton schedule={schedule} occurrence={occurrence} />
        </div>
      )}
    </li>
  );
}
