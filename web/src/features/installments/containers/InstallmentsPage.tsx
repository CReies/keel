import { useInstallments } from "../facades/installments.ts";
import type { Loan } from "../../../api/types/loans/Loan";
import { LoanTerm } from "../../../shared/ui/blocks/LoanTerm.tsx";
import { loanPath, loanTotal } from "../../loans/model/loans.ts";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { installmentsOf, type Installments } from "../model/installments.ts";
import { PurchaseRow } from "../../../shared/ui/blocks/PurchaseRow.tsx";
import { currencyName } from "../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** Everything paid in installments, of the cards and the loans, in one place. */
export function InstallmentsPage() {
  const { cards, loans, views } = useInstallments();
  const all = [cards, loans, ...views];
  const failed = all.find((q) => q.isError);
  if (failed) return <Failure title={tr("Cuotas")} error={failed.error!} onRetry={() => all.forEach((q) => q.isError && void q.refetch())} />;
  if (all.some((q) => q.isPending)) return <Loading title={tr("Cuotas")} />;
  const groups = installmentsOf(views.map((v) => v.data!), loans.data!);
  const unknown = cards.data!.filter((c) => !c.status && c.debt > 0);
  return (
    <>
      <header className="head">
        <h1>{tr("Cuotas")}</h1>
      </header>
      {!groups.length && (
        <div className="empty">
          <p>{tr("No debes compras a cuotas ni préstamos. Al registrar una compra con tarjeta puedes decir a cuántas cuotas fue.")}</p>
        </div>
      )}
      {groups.map((g) => (
        <Group key={g.currency} group={g} />
      ))}
      {unknown.map((c) => (
        <p key={c.account_id} className="hint">
          {rich("Configura el cupo y el corte para ver las cuotas de esta tarjeta.{link}", { link: <Link className="button" href={`/tarjeta?id=${c.account_id}`}>
            {tr("Configurar {name}", { name: c.name })}
          </Link> })}
        </p>
      ))}
    </>
  );
}

function Group({ group: { currency, purchases, loans, monthly, pending } }: { group: Installments }) {
  const title = tr("En {currency}", { currency: currencyName(currency) });
  return (
    <section className="sum" aria-label={title}>
      {currency !== mainCurrency() && <h2>{title}</h2>}
      <BigFigure className="grand-total" value={monthly} currency={currency} />
      <p>
        {rich("Suman tus próximas cuotas, sin los intereses de las tarjetas. En total te falta pagar {amount}.", { amount: <Amount value={pending} currency={currency} /> })}
      </p>
      <div className="reconciliation card-detail">
        {purchases.length > 0 && (
          <section aria-label={tr("Compras con tarjeta")}>
            <h2>{tr("Compras con tarjeta")}</h2>
            <ul>
              {purchases.map(({ card, purchase }) => (
                <PurchaseRow key={`${card.id} ${purchase.transaction_id}`} purchase={purchase} currency={currency} card={card} />
              ))}
            </ul>
          </section>
        )}
        {loans.length > 0 && (
          <section aria-label={tr("Préstamos")}>
            <h2>{tr("Préstamos")}</h2>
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
