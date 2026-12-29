import { useState } from "react";
import type { ScheduleDetail } from "../../../../api/types/schedules/ScheduleDetail";
import { useSearch } from "../../../../shared/lib/route.ts";
import { Failure, Loading } from "../../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../../shared/ui/elements/BigFigure.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { Pair } from "../../../../shared/ui/elements/Pair.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useSchedule } from "../../facades/schedules.ts";
import { frequencyText, isUnused } from "../../model/schedules.ts";
import { HistoryRow } from "../occurrence/HistoryRow.tsx";
import { Next } from "./Next.tsx";
import { Notices } from "../Notices.tsx";
import { PendingRow } from "../occurrence/PendingRow.tsx";
import { PriceSheet } from "./PriceSheet.tsx";
import { ScheduleSheet } from "./ScheduleSheet.tsx";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

export function SchedulePage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useSchedule(id);
  if (q.isPending) return <Loading title={tr("Programado")} />;
  if (q.isError) return <Failure title={tr("Programado")} error={q.error} onRetry={() => void q.refetch()} />;
  return <Page key={id} detail={q.data} />;
}

function Page({ detail: { schedule: s, prices, history } }: { detail: ScheduleDetail }) {
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "price" | null>(null);
  const nameOf = (id: string | null) => accounts.find((a) => a.id === id)?.name ?? "";
  const place = s.to_account_id ? tr("De {nameOf} a {nameOf2}", { nameOf: nameOf(s.account_id), nameOf2: nameOf(s.to_account_id) }) : tr("En {nameOf}", { nameOf: nameOf(s.account_id) });
  return (
    <>
      <Link className="back" href="/calendario">
        {tr("Calendario")}
      </Link>
      <header className="head">
        <h1>{s.name}</h1>
        <div className="steps">
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            {tr("Editar")}
          </button>
          <button type="button" className="button quiet" onClick={() => setSheet("price")}>
            {tr("Cambiar monto")}
          </button>
        </div>
      </header>
      <BigFigure className="grand-total" value={s.amount} currency={s.currency} />
      <p>
        {frequencyText(s.recurrence)}
        {s.recurrence.until && (
          <>
            {rich(", hasta el {date}", { date: <Day date={s.recurrence.until} /> })}
          </>
        )}
        . {place}.
      </p>
      <p className="muted">{s.automatic ? tr("Se registra solo en su fecha.") : tr("Te pregunta antes de registrarlo.")}</p>
      <div className="reconciliation card-detail">
        <div>
          <Notices schedules={[s]} />
          {s.pending.length > 0 && (
            <section aria-labelledby="t-pending">
              <h2 id="t-pending">{tr("Por confirmar")}</h2>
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
              <h2 id="t-prices">{tr("Cambios de monto")}</h2>
              <dl className="breakdown">
                {prices.map((p) => (
                  <Pair key={p.from} name={<>{rich("Desde el {date}", { date: <Day date={p.from} /> })}</>}>
                    <Amount value={p.amount} currency={s.currency} />
                  </Pair>
                ))}
              </dl>
            </section>
          )}
          <section aria-labelledby="t-history">
            <h2 id="t-history">{tr("Historial")}</h2>
            {history.length ? (
              <ul className="breakdown">
                {history.map((o) => (
                  <HistoryRow key={o.date} schedule={s} occurrence={o} />
                ))}
              </ul>
            ) : (
              <p className="muted">{tr("Todavía no se ha registrado ninguno.")}</p>
            )}
          </section>
        </div>
      </div>
      <ScheduleSheet schedule={s} open={sheet === "edit"} onClose={() => setSheet(null)} />
      <PriceSheet schedule={s} open={sheet === "price"} onClose={() => setSheet(null)} />
    </>
  );
}
