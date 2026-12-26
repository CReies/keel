import { useState } from "react";
import { useLoans } from "../api/queries.ts";
import type { Loan } from "../api/types/Loan";
import { shortDate, today } from "../shared/lib/dates.ts";
import { CURRENCY_NAME } from "../shared/lib/money.ts";
import { Progress } from "../shared/ui/elements/Progress.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { NewLoanSheet } from "./LoanSheets.tsx";
import { LoanTerm } from "./LoanTerm.tsx";
import { DIRECTION_NAME, loanPath, loanTotal } from "./model.ts";

export function Loans() {
  const q = useLoans();
  const [adding, setAdding] = useState(false);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const active = q.data.filter((l) => !l.archived);
  const archived = q.data.filter((l) => l.archived);
  const groups = [...Map.groupBy(active, (l) => `${l.direction} ${l.currency}`).values()].sort((a, b) => b[0]!.direction.localeCompare(a[0]!.direction));
  return (
    <>
      <header className="head">
        <h1>Préstamos</h1>
        <button type="button" className={active.length ? "button" : "button strong"} onClick={() => setAdding(true)}>
          Agregar préstamo
        </button>
      </header>
      {!active.length && (
        <div className="empty">
          <p>Anota lo que debes y lo que te deben. Los abonos no son gastos ni ingresos: solo los intereses.</p>
        </div>
      )}
      {groups.map((list) => {
        const { direction, currency } = list[0]!;
        const title = DIRECTION_NAME[direction] + (currency === "COP" ? "" : ` en ${CURRENCY_NAME[currency].toLowerCase()}`);
        return (
          <section key={title} className="sum" aria-label={title}>
            <h2>{title}</h2>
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
          <summary>Archivados ({archived.length})</summary>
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

function LoanRow({ loan: l }: { loan: Loan }) {
  const late = l.due !== null && l.due < today() && l.owed > 0;
  return (
    <li className="agenda-row">
      <div>
        <Link href={loanPath(l.id)}>{l.name}</Link>
      </div>
      <Amount value={l.owed} currency={l.currency} />
      <Progress value={l.repaid} of={loanTotal(l)} />
      {l.installment !== null && <LoanTerm loan={l} />}
      <p className={late ? "error wide" : "muted wide"}>
        {l.owed <= 0 ? (
          "Pagado."
        ) : (
          <>
            Pagado <Amount value={l.repaid} currency={l.currency} /> de <Amount value={loanTotal(l)} currency={l.currency} />.
          </>
        )}
        {l.due && l.owed > 0 && ` ${late ? "Debía terminar" : "Termina"} el ${shortDate(l.due)}.`}
      </p>
    </li>
  );
}
