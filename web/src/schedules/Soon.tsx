import { SOON_DAYS as DAYS, useSoon } from "../features/schedules/facades/calendar.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useSchedules } from "../features/schedules/facades/schedules.ts";
import type { Currency } from "../api/types/Currency";
import { sectionOf } from "../features/accounts/model/accounts.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { AgendaRow, Notices } from "./rows.tsx";

/** What has to be paid soon, with the cards. Income only shows up if it waits for an answer or does not come from a schedule. */
export function Soon() {
  const q = useSoon();
  const { data } = useSchedules();
  const items = [...(q.data?.overdue ?? []), ...(q.data?.items ?? [])].filter((i) => i.status === "due" || (i.status === "upcoming" && (i.flow !== "receive" || i.source !== "schedule")));
  const totals = q.data?.totals.filter((t) => t.to_pay > 0) ?? [];
  return (
    <section className="soon" aria-labelledby="t-soon">
      <header className="head">
        <h2 id="t-soon">Debo pagar pronto</h2>
        <div className="steps">
          <Link className="button quiet" href="/programados">
            Programados
          </Link>
          <Link className="button quiet" href="/calendario">
            Calendario
          </Link>
        </div>
      </header>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : (
        <>
          {totals.map((t) => (
            <BigFigure key={t.currency} className="second-total" value={t.to_pay} currency={t.currency} />
          ))}
          <p className="muted">{totals.length ? `En los próximos ${DAYS} días.` : `Nada por pagar en los próximos ${DAYS} días.`}</p>
          {totals.map((t) => (
            <Left key={t.currency} currency={t.currency} toPay={t.to_pay} />
          ))}
          <Notices schedules={data?.schedules ?? []} />
          <ul>
            {items.map((i) => (
              <AgendaRow key={i.id + i.date} item={i} schedule={i.source === "schedule" ? data?.schedules.find((s) => s.id === i.id) : undefined} showDate />
            ))}
          </ul>
        </>
      )}
    </section>
  );
}

/** What would really be left, of what is in the accounts. */
function Left({ currency, toPay }: { currency: Currency; toPay: number }) {
  const { data: accounts = [] } = useAccounts();
  const own = accounts.filter((a) => !a.archived && a.currency === currency && sectionOf(a) === "accounts");
  if (!own.length) return null;
  const left = own.reduce((s, a) => s + a.value, 0) - toPay;
  return (
    <p className={left < 0 ? "error" : undefined}>
      {left < 0 ? "Te faltarían " : "Después de pagar te quedan "}
      <Amount value={Math.abs(left)} currency={currency} />
      {left < 0 ? " en tus cuentas para pagarlo." : " en tus cuentas."}
    </p>
  );
}
