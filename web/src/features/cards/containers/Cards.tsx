import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { sectionOf } from "../../accounts/model/accounts.ts";
import { useCards } from "../facades/cards.ts";
import { totalsOf, type Totals } from "../model/cards.ts";
import { CardRow } from "../ui/CardRow.tsx";
import { LimitBar, LimitFoot } from "../ui/Limit.tsx";
import { ToPay } from "../ui/ToPay.tsx";
import { ImportLink } from "../../../shared/ui/elements/ImportLink.tsx";
import { isLocal } from "../../../shared/lib/edition.ts";
import { tr } from "../../../shared/language/tr.ts";

export function Cards() {
  const q = useCards();
  if (q.isPending) return <Loading title={tr("Tarjetas")} />;
  if (q.isError) return <Failure title={tr("Tarjetas")} error={q.error} onRetry={() => void q.refetch()} />;
  if (!q.data.length) return <NoCards />;
  return (
    <>
      {totalsOf(q.data).map((t, i) => (
        <Group key={t.currency} totals={t} main={i === 0} />
      ))}
      <div className="actions">
        <Link className="button" href="/cuotas">
          {tr("Ver compras a cuotas")}
        </Link>
      </div>
    </>
  );
}

const yours = (n: number) => (n === 1 ? tr("tu tarjeta") : tr("tus {count} tarjetas", { count: n }));

function Group({ totals: t, main }: { totals: Totals; main: boolean }) {
  const Title = main ? "h1" : "h2";
  const n = t.ready.length;
  const { data: accounts } = useAccounts();
  const have = accounts
    ?.filter((a) => !a.archived && a.currency === t.currency && sectionOf(a) === "accounts")
    .reduce((sum, a) => sum + a.balance, 0);
  return (
    <section className="cards">
      <Title>{n ? tr("Cupo disponible en {yours}", { yours: yours(n) }) : tr("Tarjetas")}</Title>
      {n > 0 && (
        <>
          <BigFigure className="grand-total" value={t.available} currency={t.currency} />
          <LimitBar cards={t.ready} />
          <LimitFoot limit={t.limit} available={t.available} currency={t.currency} />
          <ToPay totals={t} have={have} />
        </>
      )}
      <ul className="card-list">
        {[...t.ready, ...t.pending].map((c) => (
          <li key={c.account_id}>
            <CardRow card={c} />
          </li>
        ))}
      </ul>
    </section>
  );
}

const NoCards = () => (
  <div className="empty">
    <h1>{tr("Tarjetas")}</h1>
    <p>{isLocal ? tr("Agrega una cuenta de tipo tarjeta de crédito.") : tr("Agrega una cuenta de tipo tarjeta de crédito, o importa sus extractos.")}</p>
    <div className="actions">
      <Link className="button strong" href="/cuentas">
        {tr("Ir a cuentas")}
      </Link>
      {!isLocal && <ImportLink />}
    </div>
  </div>
);
