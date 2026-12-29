import type { Schedule } from "../../../../api/types/schedules/Schedule";
import { dayName } from "../../../../shared/lib/dates.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { useRecord } from "../../../transactions/containers/RecordSheet.tsx";
import type { Entry } from "../../model/month.ts";
import { scheduleOf } from "../../model/schedules.ts";
import { Mark } from "../../ui/calendar/Mark.tsx";
import { AgendaRow } from "../AgendaRow.tsx";
import { tr } from "../../../../shared/language/tr.ts";

/** Everything of the chosen day, each one opening what it is about. */
export function DayList({ date, list, schedules }: { date: string; list: Entry[]; schedules: Schedule[] | undefined }) {
  const record = useRecord();
  return (
    <section id="day" className="agenda-day" aria-labelledby="t-day">
      <h2 id="t-day">
        <Day date={date}>{dayName(date)}</Day>
      </h2>
      {!list.length && <p className="muted">{tr("Nada este día.")}</p>}
      <ul>
        {list.map((e) =>
          e.state === "recorded" ? (
            <li key={e.key} className="agenda-row">
              <div>
                <Mark state={e.state} />
                <button type="button" className="link" onClick={() => record(e.transaction)}>
                  {e.name}
                </button>
                <p className="muted">
                  {e.about}. {e.transaction.version ? tr("Registrado") : tr("Por enviar")}
                </p>
              </div>
              <Amount value={e.amount} currency={e.currency} signed={e.signed} />
            </li>
          ) : (
            <AgendaRow key={e.key} item={e.item} schedule={scheduleOf(schedules, e.item)} mark={<Mark state={e.state} said />} />
          ),
        )}
      </ul>
    </section>
  );
}
