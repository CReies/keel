import { useAccounts, useCards } from "../api/queries.ts";
import type { CardSummary } from "../api/types/CardSummary";
import { sectionOf } from "../accounts/model.ts";
import { shortDate } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { totalsOf, type Totals } from "./model.ts";
import { LimitBar, LimitFoot } from "./ui.tsx";

export function Cards() {
  const q = useCards();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  if (!q.data.length) {
    return (
      <div className="empty">
        <h1>Tarjetas</h1>
        <p>Agrega una cuenta de tipo tarjeta de crédito, o importa sus extractos.</p>
        <div className="actions">
          <Link className="button strong" href="/cuentas">
            Ir a cuentas
          </Link>
          <Link className="button" href="/importar">
            Importar
          </Link>
        </div>
      </div>
    );
  }
  return (
    <>
      {totalsOf(q.data).map((t, i) => (
        <Group key={t.currency} totals={t} main={i === 0} />
      ))}
      <div className="actions">
        <Link className="button" href="/cuotas">
          Ver compras a cuotas
        </Link>
      </div>
    </>
  );
}

function Group({ totals: t, main }: { totals: Totals; main: boolean }) {
  const Title = main ? "h1" : "h2";
  const n = t.ready.length;
  return (
    <section className="cards">
      <Title>{n ? `Cupo disponible en ${n === 1 ? "tu tarjeta" : `tus ${n} tarjetas`}` : "Tarjetas"}</Title>
      {n > 0 && (
        <>
          <BigFigure className="grand-total" value={t.available} currency={t.currency} />
          <LimitBar cards={t.ready} />
          <LimitFoot limit={t.limit} available={t.available} currency={t.currency} />
          <ToPay totals={t} />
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

/** Whether what is in the accounts covers the minimums. */
function ToPay({ totals: t }: { totals: Totals }) {
  const { data: accounts } = useAccounts();
  if (!t.minimum) return <p className="to-pay">No tienes pagos mínimos pendientes.</p>;
  const have = accounts
    ?.filter((a) => !a.archived && a.currency === t.currency && sectionOf(a) === "accounts")
    .reduce((s, a) => s + a.balance, 0);
  const several = t.ready.filter((c) => c.status!.due).length > 1;
  return (
    <p className="to-pay">
      {t.overdue && <strong className="error">Hay un pago vencido. </strong>}
      De lo usado, debes pagar <strong><Amount value={t.minimum} currency={t.currency} /></strong>
      {t.due && (several ? `; el primer pago vence el ${shortDate(t.due)}` : ` hasta el ${shortDate(t.due)}`)}.
      {have !== undefined && (
        <>
          {" "}Tienes <strong><Amount value={have} currency={t.currency} /></strong> en cuentas, {have >= t.minimum ? "te alcanza" : "no te alcanza"}.
        </>
      )}
    </p>
  );
}

function CardRow({ card: c }: { card: CardSummary }) {
  const s = c.status;
  const name = (
    <div>
      <h2>
        <Link href={`/tarjeta?id=${c.account_id}`}>{c.name}</Link>
      </h2>
      {s?.last4 && <p className="muted">Termina en {s.last4}</p>}
    </div>
  );
  if (!s) {
    return (
      <div className="card-row">
        {name}
        <p className="muted">
          Debes <Amount value={c.debt} currency={c.currency} />. Falta configurar el cupo y el corte.
        </p>
      </div>
    );
  }
  return (
    <div className="card-row">
      {name}
      <div>
        <p className="available">
          <Amount value={s.available} currency={c.currency} /> <span className="muted">disponible</span>
        </p>
        <LimitBar cards={[c]} thin />
        <LimitFoot limit={s.credit_limit} available={s.available} currency={c.currency} />
      </div>
      <div className="card-due">
        {s.minimum_pending > 0 ? (
          <>
            <p className={s.overdue ? "error" : "muted"}>
              {s.overdue ? "Pago vencido" : "Pago mínimo"}
              {s.due && <> {s.overdue ? "del" : "hasta el"} {shortDate(s.due)}</>}
            </p>
            <strong><Amount value={s.minimum_pending} currency={c.currency} /></strong>
          </>
        ) : (
          <p className="muted">Nada por pagar. Próximo corte: {shortDate(s.next_cutoff)}</p>
        )}
      </div>
    </div>
  );
}
