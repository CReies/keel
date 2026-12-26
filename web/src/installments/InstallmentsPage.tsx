import { useQueries } from "@tanstack/react-query";
import { cardQuery, useCards, useLoans } from "../api/queries.ts";
import type { Loan } from "../api/types/Loan";
import { LoanTerm } from "../loans/LoanTerm.tsx";
import { loanPath, loanTotal } from "../loans/model.ts";
import { CURRENCY_NAME } from "../shared/lib/money.ts";
import { Progress } from "../shared/ui/elements/Progress.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { installmentsOf, type Installments } from "./model.ts";
import { PurchaseRow } from "./PurchaseRow.tsx";

/** Everything paid in installments, of the cards and the loans, in one place. */
export function InstallmentsPage() {
  const cards = useCards();
  const loans = useLoans();
  const views = useQueries({ queries: (cards.data ?? []).filter((c) => c.status).map((c) => cardQuery(c.account_id)) });
  const all = [cards, loans, ...views];
  const failed = all.find((q) => q.isError);
  if (failed) return <Failure error={failed.error!} onRetry={() => all.forEach((q) => q.isError && void q.refetch())} />;
  if (all.some((q) => q.isPending)) return <Loading />;
  const groups = installmentsOf(views.map((v) => v.data!), loans.data!);
  const unknown = cards.data!.filter((c) => !c.status && c.debt > 0);
  return (
    <>
      <header className="head">
        <h1>Cuotas</h1>
      </header>
      {!groups.length && (
        <div className="empty">
          <p>No debes compras a cuotas ni préstamos. Al registrar una compra con tarjeta puedes decir a cuántas cuotas fue.</p>
        </div>
      )}
      {groups.map((g) => (
        <Group key={g.currency} group={g} />
      ))}
      {unknown.map((c) => (
        <p key={c.account_id} className="hint">
          Configura el cupo y el corte para ver las cuotas de esta tarjeta.
          <Link className="button" href={`/tarjeta?id=${c.account_id}`}>
            Configurar {c.name}
          </Link>
        </p>
      ))}
    </>
  );
}

function Group({ group: { currency, purchases, loans, monthly, pending } }: { group: Installments }) {
  const title = currency === "COP" ? "En pesos" : `En ${CURRENCY_NAME[currency].toLowerCase()}`;
  return (
    <section className="sum" aria-label={title}>
      {currency !== "COP" && <h2>{title}</h2>}
      <BigFigure className="grand-total" value={monthly} currency={currency} />
      <p>
        Suman tus próximas cuotas, sin los intereses de las tarjetas. En total te falta pagar <Amount value={pending} currency={currency} />.
      </p>
      <div className="reconciliation card-detail">
        {purchases.length > 0 && (
          <section aria-label="Compras con tarjeta">
            <h2>Compras con tarjeta</h2>
            <ul>
              {purchases.map(({ card, purchase }) => (
                <PurchaseRow key={`${card.id} ${purchase.transaction_id}`} purchase={purchase} currency={currency} card={card} />
              ))}
            </ul>
          </section>
        )}
        {loans.length > 0 && (
          <section aria-label="Préstamos">
            <h2>Préstamos</h2>
            <ul>
              {loans.map((l) => (
                <LoanRow key={l.id} loan={l} />
              ))}
            </ul>
          </section>
        )}
      </div>
    </section>
  );
}

const LoanRow = ({ loan: l }: { loan: Loan }) => (
  <li className="agenda-row">
    <div>
      <Link href={loanPath(l.id)}>{l.name}</Link>
    </div>
    <Amount value={l.owed} currency={l.currency} />
    <Progress value={l.repaid} of={loanTotal(l)} />
    <LoanTerm loan={l} />
  </li>
);
