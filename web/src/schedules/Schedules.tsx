import { useState } from "react";
import { useSchedules } from "../features/schedules/facades/schedules.ts";
import type { Schedule } from "../api/types/Schedule";
import type { ScheduleGroup } from "../api/types/ScheduleGroup";
import type { ScheduleList } from "../api/types/ScheduleList";
import type { ScheduleTotal } from "../api/types/ScheduleTotal";
import { shortDate } from "../shared/lib/dates.ts";
import { pluralize } from "../shared/lib/money.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { frequencyText, rounded, schedulePath, STATUS_TEXT } from "./model.ts";
import { Notices, PendingRow } from "./rows.tsx";
import { ScheduleSheet } from "./ScheduleSheet.tsx";

const GROUPS: [string, (s: Schedule) => boolean][] = [
  ["Suscripciones", (s) => s.subscription],
  ["Otros pagos", (s) => s.kind === "expense" && !s.subscription],
  ["Ingresos", (s) => s.kind === "income"],
  ["Transferencias", (s) => s.kind === "transfer"],
];

export function Schedules() {
  const q = useSchedules();
  const [adding, setAdding] = useState(false);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  // The form stays in the same place when the first one is saved: if it moved, it would start over.
  return (
    <>
      {q.data.schedules.length ? <List data={q.data} onAdd={() => setAdding(true)} /> : <Empty onAdd={() => setAdding(true)} />}
      <ScheduleSheet open={adding} onClose={() => setAdding(false)} />
    </>
  );
}

const AddButton = ({ onAdd }: { onAdd: () => void }) => (
  <button type="button" className="button strong" onClick={onAdd}>
    Programar
  </button>
);

function Empty({ onAdd }: { onAdd: () => void }) {
  return (
    <div className="empty">
      <h1>Programados</h1>
      <p>Agrega tus suscripciones, el arriendo o la nómina. Keel los registra en su fecha, solo o preguntándote, y te muestra cuándo toca pagar.</p>
      <div className="actions">
        <AddButton onAdd={onAdd} />
        <Link className="button" href="/calendario">
          Ver calendario
        </Link>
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
        <h1>Programados</h1>
        <div className="steps">
          <Link className="button quiet" href="/calendario">
            Calendario
          </Link>
          <AddButton onAdd={onAdd} />
        </div>
      </header>
      <div className="reconciliation schedules">
        <div>
          <Totals totals={totals} />
          <Notices schedules={schedules} />
          {pending.length > 0 && (
            <section aria-labelledby="t-pending">
              <h2 id="t-pending">Por confirmar</h2>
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
              <summary>En pausa, cancelados y terminados ({rest.length})</summary>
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

const OTHER: Record<Exclude<ScheduleGroup, "subscriptions">, string> = { payments: "Otros pagos", income: "Ingresos" };

function Totals({ totals }: { totals: ScheduleTotal[] }) {
  if (!totals.length) return null;
  const subscriptions = totals.filter((t) => t.group === "subscriptions");
  const others = totals.filter((t) => t.group !== "subscriptions");
  return (
    <section aria-labelledby="t-totals">
      <h2 id="t-totals">{subscriptions.length ? "Suscripciones al mes" : "Al mes"}</h2>
      {subscriptions.map((t) => (
        <div key={t.currency}>
          <BigFigure className="second-total" value={rounded(t.monthly, t.currency)} currency={t.currency} />
          <p className="muted">
            {pluralize(t.count, "suscripción", "suscripciones")}, <Amount value={rounded(t.yearly, t.currency)} currency={t.currency} /> al año.
          </p>
        </div>
      ))}
      {others.length > 0 && (
        <ul className="breakdown">
          {others.map((t) => (
            <li key={t.group + t.currency}>
              <span>{OTHER[t.group as keyof typeof OTHER]}</span>
              <span>
                <Amount value={rounded(t.monthly, t.currency)} currency={t.currency} signed={t.group === "income"} /> <span className="muted">al mes</span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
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

function ScheduleRow({ schedule: s }: { schedule: Schedule }) {
  return (
    <li className="agenda-row">
      <div>
        <Link href={schedulePath(s.id)}>{s.name}</Link>
        <p className="muted">
          {frequencyText(s.recurrence)}. {s.next ? `Próximo: ${shortDate(s.next.date)}` : s.finished ? "Terminado" : STATUS_TEXT[s.status]}
        </p>
      </div>
      <Amount value={s.amount} currency={s.currency} signed={s.kind === "income"} />
    </li>
  );
}
