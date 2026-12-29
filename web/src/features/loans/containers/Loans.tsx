import { useState } from "react";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useLoans } from "../facades/loans.ts";
import { DIRECTION_NAME, loanPath } from "../model/loans.ts";
import { LoanRow } from "../ui/LoanRow.tsx";
import { NewLoanSheet } from "./NewLoanSheet.tsx";
import { currencyName } from "../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

export function Loans() {
  const q = useLoans();
  const [adding, setAdding] = useState(false);
  if (q.isPending) return <Loading title={tr("Préstamos")} />;
  if (q.isError) return <Failure title={tr("Préstamos")} error={q.error} onRetry={() => void q.refetch()} />;
  const active = q.data.filter((l) => !l.archived);
  const archived = q.data.filter((l) => l.archived);
  const groups = [...Map.groupBy(active, (l) => `${l.direction} ${l.currency}`).values()].sort((a, b) => b[0]!.direction.localeCompare(a[0]!.direction));
  return (
    <>
      <header className="head">
        <h1>{tr("Préstamos")}</h1>
        <button type="button" className={active.length ? "button" : "button strong"} onClick={() => setAdding(true)}>
          {tr("Agregar préstamo")}
        </button>
      </header>
      {!active.length && (
        <div className="empty">
          <p>{tr("Anota lo que debes y lo que te deben. Los abonos no son gastos ni ingresos: solo los intereses.")}</p>
        </div>
      )}
      {groups.map((list) => {
        const { direction, currency } = list[0]!;
        const title = currency === mainCurrency() ? DIRECTION_NAME[direction] : tr("{section} en {currency}", { section: DIRECTION_NAME[direction], currency: currencyName(currency) });
        return (
          <section key={title} className="sum" aria-labelledby={`t-${direction}-${currency}`}>
            <h2 id={`t-${direction}-${currency}`}>{title}</h2>
            <BigFigure className="grand-total" value={list.reduce((s, l) => s + l.owed, 0)} currency={currency} />
            <ul>
              {list.map((l) => (
                <LoanRow key={l.id} loan={l} />
              ))}
            </ul>
          </section>
        );
      })}
      {archived.length > 0 && (
        <details className="archived">
          <summary>{tr("Archivados ({length})", { length: archived.length })}</summary>
          <ul>
            {archived.map((l) => (
              <li key={l.id}>
                <Link className="line" href={loanPath(l.id)}>
                  <span>
                    {l.name}
                    <span className="status muted">{DIRECTION_NAME[l.direction]}</span>
                  </span>
                  <Amount value={l.repaid} currency={l.currency} />
                </Link>
              </li>
            ))}
          </ul>
        </details>
      )}
      <NewLoanSheet open={adding} onClose={() => setAdding(false)} />
    </>
  );
}
