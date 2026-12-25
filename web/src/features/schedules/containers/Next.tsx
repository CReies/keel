import type { NextOccurrence } from "../../../api/types/NextOccurrence";
import type { Schedule } from "../../../api/types/Schedule";
import type { ScheduleStatus } from "../../../api/types/ScheduleStatus";
import { relativeDay, today } from "../../../shared/lib/dates.ts";
import { navigate } from "../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { DeleteButton } from "../../../shared/ui/blocks/DeleteButton.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useStatus } from "../facades/actions.ts";
import { useDeleteSchedule } from "../facades/schedules.ts";
import { ConfirmButton } from "./ConfirmButton.tsx";
import { SkipButton } from "./SkipButton.tsx";

const TITLE: Record<ScheduleStatus, string> = { active: "Lo próximo", paused: "En pausa", cancelled: "Cancelado" };

/** The next date of a schedule, and what can be done with it from now on. */
export function Next({ schedule: s, deletable }: { schedule: Schedule; deletable: boolean }) {
  const status = useStatus(s);
  const remove = useDeleteSchedule(s);
  const active = s.status === "active";
  return (
    <section aria-labelledby="t-next">
      <h2 id="t-next">{TITLE[s.status]}</h2>
      {active && s.next && <NextRow schedule={s} next={s.next} />}
      {active && s.finished && <p className="muted">No quedan fechas.</p>}
      {!active && s.stopped_from && (
        <p className="muted">
          Desde el <Day date={s.stopped_from} /> no se registra nada. Al reanudarlo sigue con la próxima fecha, sin cobrar lo que pasó en medio.
        </p>
      )}
      <div className="actions">
        {!active && (
          <button type="button" className="button strong" disabled={status.pending} onClick={() => status.set("active")}>
            Reanudar
          </button>
        )}
        {active && !s.finished && (
          <button type="button" className="button" disabled={status.pending} onClick={() => status.set("paused")}>
            Pausar
          </button>
        )}
        {s.status !== "cancelled" && !s.finished && (
          <button type="button" className="button danger" disabled={status.pending} onClick={() => status.set("cancelled")}>
            Cancelar {s.subscription ? "suscripción" : "programado"}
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
        <ConfirmButton schedule={s} occurrence={{ ...n, candidate: null }} label="Registrar ya" />
        <SkipButton schedule={s} date={n.date} label="Omitir esta vez" />
      </div>
    </li>
  </ul>
);
