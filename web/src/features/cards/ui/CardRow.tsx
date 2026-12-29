import type { CardSummary } from "../../../api/types/cards/CardSummary";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { LimitBar, LimitFoot } from "./Limit.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function CardRow({ card: c }: { card: CardSummary }) {
  const s = c.status;
  const name = (
    <div>
      <h2>
        <Link href={`/tarjeta?id=${c.account_id}`}>{c.name}</Link>
      </h2>
      {s?.last4 && <p className="muted">{tr("Termina en {last4}", { last4: s.last4 })}</p>}
    </div>
  );
  if (!s) {
    return (
      <article className="card-row">
        {name}
        <p className="muted">
          {rich("Debes {amount}. Falta configurar el cupo y el corte.", { amount: <Amount value={c.debt} currency={c.currency} /> })}
        </p>
      </article>
    );
  }
  return (
    <article className="card-row">
      {name}
      <div>
        <p className="available">
          <Amount value={s.available} currency={c.currency} /> <span className="muted">{tr("disponible")}</span>
        </p>
        <LimitBar cards={[c]} thin />
        <LimitFoot limit={s.credit_limit} available={s.available} currency={c.currency} />
      </div>
      <div className="card-due">
        {s.minimum_pending > 0 ? (
          <>
            <p className={s.overdue ? "error" : "muted"}>
              {!s.due && (s.overdue ? tr("Pago vencido") : tr("Pago mínimo"))}
              {s.due && rich(s.overdue ? "Pago vencido del {date}" : "Pago mínimo hasta el {date}", { date: <Day date={s.due} /> })}
            </p>
            <strong><Amount value={s.minimum_pending} currency={c.currency} /></strong>
          </>
        ) : (
          <p className="muted">{rich("Nada por pagar. Próximo corte: {date}", { date: <Day date={s.next_cutoff} /> })}</p>
        )}
      </div>
    </article>
  );
}
