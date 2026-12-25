import type { CardSummary } from "../../../api/types/CardSummary";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { LimitBar, LimitFoot } from "./Limit.tsx";

export function CardRow({ card: c }: { card: CardSummary }) {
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
      <article className="card-row">
        {name}
        <p className="muted">
          Debes <Amount value={c.debt} currency={c.currency} />. Falta configurar el cupo y el corte.
        </p>
      </article>
    );
  }
  return (
    <article className="card-row">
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
              {s.due && <> {s.overdue ? "del" : "hasta el"} <Day date={s.due} /></>}
            </p>
            <strong><Amount value={s.minimum_pending} currency={c.currency} /></strong>
          </>
        ) : (
          <p className="muted">Nada por pagar. Próximo corte: <Day date={s.next_cutoff} /></p>
        )}
      </div>
    </article>
  );
}
