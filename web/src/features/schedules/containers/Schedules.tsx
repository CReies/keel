import { useState } from "react";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import type { ScheduleList } from "../../../api/types/schedules/ScheduleList";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useSchedules } from "../facades/schedules.ts";
import { ScheduleRow } from "../ui/ScheduleRow.tsx";
import { Totals } from "../ui/Totals.tsx";
import { Notices } from "./Notices.tsx";
import { PendingRow } from "./occurrence/PendingRow.tsx";
import { ScheduleSheet } from "./schedule/ScheduleSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";

const GROUPS: [string, (s: Schedule) => boolean][] = [
  [tr("Suscripciones"), (s) => s.subscription],
  [tr("Otros pagos"), (s) => s.kind === "expense" && !s.subscription],
  [tr("Ingresos"), (s) => s.kind === "income"],
  [tr("Transferencias"), (s) => s.kind === "transfer"],
];

export function Schedules() {
  const q = useSchedules();
  const [adding, setAdding] = useState(false);
  if (q.isPending) return <Loading title={tr("Programados")} />;
  if (q.isError) return <Failure title={tr("Programados")} error={q.error} onRetry={() => void q.refetch()} />;
  // The form stays in the same place when the first one is saved: if it moved, it would start over.
  return (
    <>
      <Link className="back" href="/calendario">
        {tr("Calendario")}
      </Link>
      {q.data.schedules.length ? <List data={q.data} onAdd={() => setAdding(true)} /> : <Empty onAdd={() => setAdding(true)} />}
      <ScheduleSheet open={adding} onClose={() => setAdding(false)} />
    </>
  );
}

const AddButton = ({ onAdd }: { onAdd: () => void }) => (
  <button type="button" className="button strong" onClick={onAdd}>
    {tr("Programar")}
  </button>
);

function Empty({ onAdd }: { onAdd: () => void }) {
  return (
    <div className="empty">
      <h1>{tr("Programados")}</h1>
      <p>{tr("Agrega tus suscripciones, el arriendo o la nómina. Keel los registra en su fecha, solo o preguntándote, y te muestra cuándo toca pagar.")}</p>
      <div className="actions">
        <AddButton onAdd={onAdd} />
      </div>
    </div>
  );
}

function List({ data: { schedules, totals }, onAdd }: { data: ScheduleList; onAdd: () => void }) {
  const live = schedules.filter((s) => s.status === "active" && !s.finished);
  const rest = schedules.filter((s) => !live.includes(s));
  const pending = schedules.flatMap((s) => s.pending.map((o) => ({ s, o }))).sort((a, b) => a.o.date.localeCompare(b.o.date));
  return (
    <>
      <header className="head">
        <h1>{tr("Programados")}</h1>
        <div className="steps">
          <AddButton onAdd={onAdd} />
        </div>
      </header>
      <div className="reconciliation schedules">
        <div>
          <Totals totals={totals} />
          <Notices schedules={schedules} />
          {pending.length > 0 && (
            <section aria-labelledby="t-pending">
              <h2 id="t-pending">{tr("Por confirmar")}</h2>
              <ul>
                {pending.map(({ s, o }) => (
                  <PendingRow key={`${s.id}${o.date}`} schedule={s} occurrence={o} />
                ))}
              </ul>
            </section>
          )}
        </div>
        <div>
          {GROUPS.map(([title, belongs]) => (
            <Group key={title} title={title} list={live.filter(belongs)} />
          ))}
          {rest.length > 0 && (
            <details open={!live.length}>
              <summary>{tr("En pausa, cancelados y terminados ({length})", { length: rest.length })}</summary>
              <ul>
                {rest.map((s) => (
                  <ScheduleRow key={s.id} schedule={s} />
                ))}
              </ul>
            </details>
          )}
        </div>
      </div>
    </>
  );
}

function Group({ title, list }: { title: string; list: Schedule[] }) {
  if (!list.length) return null;
  return (
    <section>
      <h2>{title}</h2>
      <ul>
        {[...list]
          .sort((a, b) => a.next!.date.localeCompare(b.next!.date))
          .map((s) => (
            <ScheduleRow key={s.id} schedule={s} />
          ))}
      </ul>
    </section>
  );
}
