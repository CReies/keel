import { useState } from "react";
import type { ScheduleDetail } from "../../../api/types/ScheduleDetail";
import { useSearch } from "../../../shared/lib/route.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useSchedule } from "../facades/schedules.ts";
import { frequencyText, isUnused } from "../model/schedules.ts";
import { HistoryRow } from "./HistoryRow.tsx";
import { Next } from "./Next.tsx";
import { Notices } from "./Notices.tsx";
import { PendingRow } from "./PendingRow.tsx";
import { PriceSheet } from "./PriceSheet.tsx";
import { ScheduleSheet } from "./ScheduleSheet.tsx";

export function SchedulePage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useSchedule(id);
  if (q.isPending) return <Loading title="Programado" />;
  if (q.isError) return <Failure title="Programado" error={q.error} onRetry={() => void q.refetch()} />;
  return <Page key={id} detail={q.data} />;
}

function Page({ detail: { schedule: s, prices, history } }: { detail: ScheduleDetail }) {
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "price" | null>(null);
  const nameOf = (id: string | null) => accounts.find((a) => a.id === id)?.name ?? "";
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
        {s.recurrence.until && (
          <>
            , hasta el <Day date={s.recurrence.until} />
          </>
        )}
        . {place}.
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
          <Next schedule={s} deletable={isUnused(history)} />
        </div>
        <div>
          {prices.length > 1 && (
            <section aria-labelledby="t-prices">
              <h2 id="t-prices">Cambios de monto</h2>
              <dl className="breakdown">
                {prices.map((p) => (
                  <Pair key={p.from} name={<>Desde el <Day date={p.from} /></>}>
                    <Amount value={p.amount} currency={s.currency} />
                  </Pair>
                ))}
              </dl>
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
