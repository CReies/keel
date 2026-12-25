import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useSchedule } from "../features/schedules/facades/schedules.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { PastOccurrence } from "../api/types/PastOccurrence";
import type { Schedule } from "../api/types/Schedule";
import type { ScheduleDetail } from "../api/types/ScheduleDetail";
import { shortDate, today, relativeDay } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../shared/lib/route.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { useResolve, useStatus } from "./actions.ts";
import { frequencyText, OCCURRENCE_TEXT } from "./model.ts";
import { PriceSheet } from "./PriceSheet.tsx";
import { ConfirmButton, Notices, PendingRow, SkipButton } from "./rows.tsx";
import { ScheduleSheet } from "./ScheduleSheet.tsx";

export function SchedulePage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useSchedule(id);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return <Page key={id} detail={q.data} />;
}

function Page({ detail: { schedule: s, prices, history } }: { detail: ScheduleDetail }) {
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "price" | null>(null);
  const status = useStatus(s);
  const remove = useWrite(() => request<null>("DELETE", `/schedules/${s.id}?version=${s.version}`));
  const nameOf = (id: string | null) => accounts.find((a) => a.id === id)?.name ?? "";
  const active = s.status === "active";
  const place = s.to_account_id ? `De ${nameOf(s.account_id)} a ${nameOf(s.to_account_id)}` : `En ${nameOf(s.account_id)}`;
  return (
    <>
      <Link className="back" href="/programados">
        Programados
      </Link>
      <header className="head">
        <h1>{s.name}</h1>
        <div className="steps">
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            Editar
          </button>
          <button type="button" className="button quiet" onClick={() => setSheet("price")}>
            Cambiar monto
          </button>
        </div>
      </header>
      <BigFigure className="grand-total" value={s.amount} currency={s.currency} />
      <p>
        {frequencyText(s.recurrence)}
        {s.recurrence.until && `, hasta el ${shortDate(s.recurrence.until)}`}. {place}.
      </p>
      <p className="muted">{s.automatic ? "Se registra solo en su fecha." : "Te pregunta antes de registrarlo."}</p>
      <div className="reconciliation card-detail">
        <div>
          <Notices schedules={[s]} />
          {s.pending.length > 0 && (
            <section aria-labelledby="t-pending">
              <h2 id="t-pending">Por confirmar</h2>
              <ul>
                {s.pending.map((o) => (
                  <PendingRow key={o.date} schedule={s} occurrence={o} linked={false} />
                ))}
              </ul>
            </section>
          )}
          <section aria-labelledby="t-next">
            <h2 id="t-next">{active ? "Lo próximo" : s.status === "paused" ? "En pausa" : "Cancelado"}</h2>
            {active && s.next && (
              <ul>
                <li className="agenda-row">
                  <div>
                    {shortDate(s.next.date)}
                    <p className="muted">{relativeDay(s.next.date, today())}</p>
                  </div>
                  <Amount value={s.next.amount} currency={s.currency} signed={s.kind === "income"} />
                  <div className="row-actions">
                    <ConfirmButton schedule={s} occurrence={{ ...s.next, candidate: null }} label="Registrar ya" />
                    <SkipButton schedule={s} date={s.next.date} label="Omitir esta vez" />
                  </div>
                </li>
              </ul>
            )}
            {active && s.finished && <p className="muted">No quedan fechas.</p>}
            {!active && s.stopped_from && (
              <p className="muted">
                Desde el {shortDate(s.stopped_from)} no se registra nada. Al reanudarlo sigue con la próxima fecha, sin cobrar lo que pasó en medio.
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
              {!history.some((o) => o.transaction_id || o.status === "deleted") && (
                <button
                  type="button"
                  className="button danger"
                  disabled={remove.isPending}
                  onClick={() =>
                    // The page is gone once it refreshes: this hangs from the promise, which outlives it.
                    void remove.mutateAsync(undefined).then(() => {
                      navigate("/programados", { replace: true });
                      notify(`${s.name} eliminado`);
                    }, notifyError)
                  }
                >
                  Eliminar
                </button>
              )}
            </div>
          </section>
        </div>
        <div>
          {prices.length > 1 && (
            <section aria-labelledby="t-prices">
              <h2 id="t-prices">Cambios de monto</h2>
              <ul className="breakdown">
                {prices.map((p) => (
                  <li key={p.from}>
                    <span>Desde el {shortDate(p.from)}</span>
                    <Amount value={p.amount} currency={s.currency} />
                  </li>
                ))}
              </ul>
            </section>
          )}
          <section aria-labelledby="t-history">
            <h2 id="t-history">Historial</h2>
            {history.length ? (
              <ul className="breakdown">
                {history.map((o) => (
                  <HistoryRow key={o.date} schedule={s} occurrence={o} />
                ))}
              </ul>
            ) : (
              <p className="muted">Todavía no se ha registrado ninguno.</p>
            )}
          </section>
        </div>
      </div>
      <ScheduleSheet schedule={s} open={sheet === "edit"} onClose={() => setSheet(null)} />
      <PriceSheet schedule={s} open={sheet === "price"} onClose={() => setSheet(null)} />
    </>
  );
}

function HistoryRow({ schedule: s, occurrence: o }: { schedule: Schedule; occurrence: PastOccurrence }) {
  const { reopen, pending } = useResolve(s, o.date);
  return (
    <li>
      <span>
        {shortDate(o.date)} <span className="muted">{OCCURRENCE_TEXT[o.status]}</span>
      </span>
      {o.transaction_id && o.amount !== null && <Amount value={o.amount} currency={s.currency} />}
      {(o.status === "skipped" || o.status === "deleted") && (
        <button type="button" className="button quiet" disabled={pending} aria-label={`Volver a abrir ${shortDate(o.date)}`} onClick={reopen}>
          Volver a abrir
        </button>
      )}
    </li>
  );
}
