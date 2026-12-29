import type { NextOccurrence } from "../../../../api/types/schedules/NextOccurrence";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import type { ScheduleStatus } from "../../../../api/types/schedules/ScheduleStatus";
import { relativeDay, today } from "../../../../shared/lib/dates.ts";
import { navigate } from "../../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../../shared/lib/toasts.ts";
import { DeleteButton } from "../../../../shared/ui/blocks/DeleteButton.tsx";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { useStatus } from "../../facades/actions.ts";
import { useDeleteSchedule } from "../../facades/schedules.ts";
import { ConfirmButton } from "../occurrence/ConfirmButton.tsx";
import { SkipButton } from "../occurrence/SkipButton.tsx";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

const TITLE: Record<ScheduleStatus, string> = { active: tr("Lo próximo"), paused: tr("En pausa"), cancelled: tr("Cancelado") };

/** The next date of a schedule, and what can be done with it from now on. */
export function Next({ schedule: s, deletable }: { schedule: Schedule; deletable: boolean }) {
  const status = useStatus(s);
  const remove = useDeleteSchedule(s);
  const active = s.status === "active";
  return (
    <section aria-labelledby="t-next">
      <h2 id="t-next">{TITLE[s.status]}</h2>
      {active && s.next && <NextRow schedule={s} next={s.next} />}
      {active && s.finished && <p className="muted">{tr("No quedan fechas.")}</p>}
      {!active && s.stopped_from && (
        <p className="muted">
          {rich("Desde el {date} no se registra nada. Al reanudarlo sigue con la próxima fecha, sin cobrar lo que pasó en medio.", { date: <Day date={s.stopped_from} /> })}
        </p>
      )}
      <div className="actions">
        {!active && (
          <button type="button" className="button strong" disabled={status.pending} onClick={() => status.set("active")}>
            {tr("Reanudar")}
          </button>
        )}
        {active && !s.finished && (
          <button type="button" className="button" disabled={status.pending} onClick={() => status.set("paused")}>
            {tr("Pausar")}
          </button>
        )}
        {s.status !== "cancelled" && !s.finished && (
          <button type="button" className="button danger" disabled={status.pending} onClick={() => status.set("cancelled")}>
            {s.subscription ? tr("Cancelar suscripción") : tr("Cancelar programado")}
          </button>
        )}
        {deletable && (
          <DeleteButton
            name={s.name}
            pending={remove.isPending}
            onConfirm={() =>
              // The page is gone once it refreshes: this hangs from the promise, which outlives it.
              void remove.mutateAsync(undefined).then(() => {
                navigate("/programados", { replace: true });
                notify(`${s.name} eliminado`);
              }, notifyError)
            }
          />
        )}
      </div>
    </section>
  );
}

const NextRow = ({ schedule: s, next: n }: { schedule: Schedule; next: NextOccurrence }) => (
  <ul>
    <li className="agenda-row">
      <div>
        <Day date={n.date} />
        <p className="muted">{relativeDay(n.date, today())}</p>
      </div>
      <Amount value={n.amount} currency={s.currency} signed={s.kind === "income"} />
      <div className="row-actions">
        <ConfirmButton schedule={s} occurrence={{ ...n, candidate: null }} label={tr("Registrar ya")} />
        <SkipButton schedule={s} date={n.date} label={tr("Omitir esta vez")} />
      </div>
    </li>
  </ul>
);
