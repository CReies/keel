import { LoanTerm } from "../../../shared/ui/blocks/LoanTerm.tsx";
import type { Loan } from "../../../api/types/loans/Loan";
import { today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { loanPath, loanTotal } from "../model/loans.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function LoanRow({ loan: l }: { loan: Loan }) {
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
          tr("Pagado.")
        ) : (
          <>
            {rich("Pagado {amount} de {amount2}.", { amount: <Amount value={l.repaid} currency={l.currency} />, amount2: <Amount value={loanTotal(l)} currency={l.currency} /> })}
          </>
        )}
        {l.due && l.owed > 0 && (
          <>
            {" "}
            {rich(late ? "Debía terminar el {date}." : "Termina el {date}.", { date: <Day date={l.due} /> })}
          </>
        )}
      </p>
    </li>
  );
}
