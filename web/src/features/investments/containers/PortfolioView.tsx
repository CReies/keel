import type { Portfolio } from "../../../api/types/investments/Portfolio";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { inCurrency, investmentPath } from "../model/investments.ts";
import { AddButtons, type Add } from "../ui/AddButtons.tsx";
import { Gain } from "../ui/Gain.tsx";
import { Holdings } from "../ui/Holdings.tsx";
import { Prices } from "./prices/Prices.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** Everything invested, account by account. */
export function PortfolioView({ portfolio, onAdd }: { portfolio: Portfolio; onAdd: Add }) {
  return (
    <>
      <header className="head">
        <h1>{tr("Inversiones")}</h1>
      </header>
      {portfolio.totals.map((t) => (
        <section key={t.currency} className="invested" aria-label={tr("Total en {inCurrency}", { inCurrency: inCurrency(t.currency) })}>
          <BigFigure className="grand-total" value={t.value} currency={t.currency} />
          <Gain gain={t.gain} value={t.value} currency={t.currency} />
        </section>
      ))}
      <AddButtons onAdd={onAdd} />
      {portfolio.accounts.map((a) => (
        <section key={a.id} className="platform" aria-labelledby={`t-${a.id}`}>
          <header className="line">
            <h2 id={`t-${a.id}`}>
              <Link href={investmentPath(a.id)}>{a.name}</Link>
            </h2>
            <Amount value={a.value} currency={a.currency} />
          </header>
          <Holdings account={a} />
        </section>
      ))}
      <Prices portfolio={portfolio} />
    </>
  );
}
