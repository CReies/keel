import type { Loan } from "../api/types/Loan";
import { pluralize } from "../shared/lib/money.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";

/** How many installments are left and how much each one is, or what is missing to know it. */
export function LoanTerm({ loan: l }: { loan: Loan }) {
  if (l.owed <= 0) return null;
  if (l.installment === null) {
    return l.direction === "borrowed" ? <p className="wide muted">Escribe el valor de la cuota al editar el préstamo y Keel dirá cuántas faltan.</p> : null;
  }
  const left = l.installments_left;
  return (
    <>
      <p className="wide">
        <strong>
          {left === null ? (
            <>
              Cuota de <Amount value={l.installment} currency={l.currency} />
            </>
          ) : (
            <>
              {left === 1 ? "Queda" : "Quedan"} {pluralize(left, "cuota")} de <Amount value={l.installment} currency={l.currency} />
            </>
          )}
        </strong>
      </p>
      {left === null && <p className="wide muted">No alcanza a cubrir los intereses: así la deuda no termina.</p>}
      {l.installment_guessed && <p className="wide muted">Calculado con tus abonos. Al editar el préstamo puedes escribir la cuota exacta.</p>}
    </>
  );
}
