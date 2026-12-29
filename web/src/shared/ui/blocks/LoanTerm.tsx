import type { Loan } from "../../../api/types/loans/Loan";
import { pluralize } from "../../lib/money/money.ts";
import { Amount } from "../elements/Amount.tsx";
import { tr } from "../../language/tr.ts";
import { rich } from "../../language/Rich.tsx";

/** How many installments are left and how much each one is, or what is missing to know it. */
export function LoanTerm({ loan: l }: { loan: Loan }) {
  if (l.owed <= 0) return null;
  if (l.installment === null) {
    return l.direction === "borrowed" ? <p className="wide muted">{tr("Escribe el valor de la cuota al editar el préstamo y Keel dirá cuántas faltan.")}</p> : null;
  }
  const left = l.installments_left;
  return (
    <>
      <p className="wide">
        <strong>
          {left === null ? (
            <>
              {rich("Cuota de {amount}", { amount: <Amount value={l.installment} currency={l.currency} /> })}
            </>
          ) : (
            <>
              {rich(left === 1 ? "Queda {count} de {amount}" : "Quedan {count} de {amount}", { count: pluralize(left, "cuota"), amount: <Amount value={l.installment} currency={l.currency} /> })}
            </>
          )}
        </strong>
      </p>
      {left === null && <p className="wide muted">{tr("No alcanza a cubrir los intereses: así la deuda no termina.")}</p>}
      {l.installment_guessed && <p className="wide muted">{tr("Calculado con tus abonos. Al editar el préstamo puedes escribir la cuota exacta.")}</p>}
    </>
  );
}
