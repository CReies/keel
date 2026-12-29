import type { Currency } from "../../../api/types/shared/Currency";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { sectionOf } from "../../accounts/model/accounts.ts";
import { SOON_DAYS, useSoon } from "../facades/calendar.ts";
import { useSchedules } from "../facades/schedules.ts";
import { scheduleOf } from "../model/schedules.ts";
import { AgendaRow } from "./AgendaRow.tsx";
import { Notices } from "./Notices.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** What has to be paid soon, with the cards. Income only shows up if it waits for an answer or does not come from a schedule. */
export function Soon() {
  return (
    <section className="soon" aria-labelledby="t-soon">
      <header className="head">
        <h2 id="t-soon">{tr("Debo pagar pronto")}</h2>
        <div className="steps">
          <Link className="button quiet" href="/calendario">
            {tr("Calendario")}
          </Link>
        </div>
      </header>
      <Upcoming />
    </section>
  );
}

function Upcoming() {
  const q = useSoon();
  const { data } = useSchedules();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const items = [...q.data.overdue, ...q.data.items].filter((i) => i.status === "due" || (i.status === "upcoming" && (i.flow !== "receive" || i.source !== "schedule")));
  const totals = q.data.totals.filter((t) => t.to_pay > 0);
  return (
    <>
      {totals.map((t) => (
        <BigFigure key={t.currency} className="second-total" value={t.to_pay} currency={t.currency} />
      ))}
      <p className="muted">{totals.length ? tr("En los próximos {SOON_DAYS} días.", { SOON_DAYS }) : tr("Nada por pagar en los próximos {SOON_DAYS} días.", { SOON_DAYS })}</p>
      {totals.map((t) => (
        <Left key={t.currency} currency={t.currency} toPay={t.to_pay} />
      ))}
      <Notices schedules={data?.schedules ?? []} />
      <ul>
        {items.map((i) => (
          <AgendaRow key={i.id + i.date} item={i} schedule={scheduleOf(data?.schedules, i)} showDate />
        ))}
      </ul>
    </>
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
      {rich(left < 0 ? "Te faltarían {amount} en tus cuentas para pagarlo." : "Después de pagar te quedan {amount} en tus cuentas.", { amount: <Amount value={Math.abs(left)} currency={currency} /> })}
    </p>
  );
}
