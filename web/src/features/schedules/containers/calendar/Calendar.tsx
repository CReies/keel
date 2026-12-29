import { useState } from "react";
import { monthName, monthOffset, today } from "../../../../shared/lib/dates.ts";
import { useWide } from "../../../../shared/lib/device/media.ts";
import { navigate, useSearch } from "../../../../shared/lib/route.ts";
import { Icon, NEXT, PREVIOUS } from "../../../../shared/ui/elements/Icon.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { readShown } from "../../model/month.ts";
import { Month } from "./Month.tsx";
import { ScheduleSheet } from "../schedule/ScheduleSheet.tsx";
import { tr } from "../../../../shared/language/tr.ts";

/** The chosen month and day stay in the address: going back from what was opened finds them. */
const show = (query: string) => navigate(`/calendario${query}`, { replace: true });

function select(date: string) {
  show(`?dia=${date}`);
  // With the grid filling the screen, the list of the day would change out of sight.
  requestAnimationFrame(() => document.getElementById("day")?.scrollIntoView({ block: "nearest" }));
}

export function CalendarPage() {
  const current = monthOffset(today(), 0);
  const { month, day } = readShown(useSearch(), today());
  const [adding, setAdding] = useState(false);
  const go = (to: string) => show(to === current ? "" : `?mes=${to.slice(0, 7)}`);
  // On the phone it goes with the other actions: the name of the month and the arrows keep their line.
  const wide = useWide();
  const back = (month !== current || (day && day !== today())) && (
    <button type="button" className="button quiet" onClick={() => show("")}>
      {tr("Hoy")}
    </button>
  );
  return (
    <>
      <header className="head month-head">
        <h1 className="month-title" aria-live="polite">{monthName(month)}</h1>
        <div className="steps">
          <button type="button" className="button quiet step" aria-label={tr("Mes anterior")} onClick={() => go(monthOffset(month, -1))}>
            <Icon d={PREVIOUS} size={20} />
          </button>
          {wide && back}
          <button type="button" className="button quiet step" aria-label={tr("Mes siguiente")} onClick={() => go(monthOffset(month, 1))}>
            <Icon d={NEXT} size={20} />
          </button>
        </div>
      </header>
      <div className="actions">
        <Link className="button" href="/programados">
          {tr("Programados")}
        </Link>
        <button type="button" className="button strong" onClick={() => setAdding(true)}>
          {tr("Programar")}
        </button>
        {!wide && back}
      </div>
      <Month month={month} day={day} onSelect={select} onMove={(n) => go(monthOffset(month, n))} />
      <ScheduleSheet open={adding} onClose={() => setAdding(false)} />
    </>
  );
}
