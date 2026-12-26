import { LoanTerm } from "../../../shared/ui/blocks/LoanTerm.tsx";
import type { Loan } from "../../../api/types/Loan";
import { today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { loanPath, loanTotal } from "../model/loans.ts";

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
          "Pagado."
        ) : (
          <>
            Pagado <Amount value={l.repaid} currency={l.currency} /> de <Amount value={loanTotal(l)} currency={l.currency} />.
          </>
        )}
        {l.due && l.owed > 0 && (
          <>
            {late ? " Debía terminar" : " Termina"} el <Day date={l.due} />.
          </>
        )}
      </p>
    </li>
  );
}
