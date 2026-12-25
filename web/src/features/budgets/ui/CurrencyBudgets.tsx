import type { Category } from "../../../api/types/Category";
import type { Currency } from "../../../api/types/Currency";
import type { CurrencyBudget } from "../../../api/types/CurrencyBudget";
import { CURRENCY_NAME } from "../../../shared/lib/money.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { perDay, sortLines, type BudgetRow } from "../model/budgets.ts";

type Props = { budget: CurrencyBudget; daysLeft: number; categories: Category[]; onEdit: (l: BudgetRow) => void };

/** How much is left of everything budgeted in a currency, and of each category. */
export function CurrencyBudgets({ budget: b, daysLeft, categories, onEdit }: Props) {
  const left = b.limit - b.spent;
  const daily = perDay(left, daysLeft);
  return (
    <section className="invested" aria-label={`Presupuestos en ${CURRENCY_NAME[b.currency].toLowerCase()}`}>
      <BigFigure className="grand-total" value={Math.abs(left)} currency={b.currency} />
      <p>
        {left < 0 ? "Es lo que te pasaste. " : "Es lo que te queda. "}Has gastado <Amount value={b.spent} currency={b.currency} /> de <Amount value={b.limit} currency={b.currency} />.
        {daily > 0 && (
          <>
            {" "}
            Son <Amount value={daily} currency={b.currency} /> al día hasta fin de mes.
          </>
        )}
      </p>
      <ul className="budgets">
        {sortLines(b.lines, categories).map((l) => (
          <Row key={l.category_id} row={l} currency={b.currency} onEdit={onEdit} />
        ))}
      </ul>
      {b.outside !== 0 && (
        <p className="line">
          <span>Gastado en lo que no tiene presupuesto</span>
          <Amount value={b.outside} currency={b.currency} />
        </p>
      )}
    </section>
  );
}

const Row = ({ row: l, currency, onEdit }: { row: BudgetRow; currency: Currency; onEdit: Props["onEdit"] }) => (
  <li className={l.inside ? "agenda-row inside" : "agenda-row"}>
    <div>
      <button type="button" className="link" aria-label={`Editar el presupuesto de ${l.name}`} onClick={() => onEdit(l)}>
        {l.name}
      </button>
    </div>
    <span>
      <Amount value={l.spent} currency={currency} /> <span className="muted">de <Amount value={l.limit} currency={currency} /></span>
    </span>
    <Progress value={l.spent} of={l.limit} over={l.spent > l.limit} />
    <p className={l.spent > l.limit ? "error wide" : "muted wide"}>
      {l.spent > l.limit ? "Te pasaste por " : "Quedan "}
      <Amount value={Math.abs(l.limit - l.spent)} currency={currency} />
    </p>
  </li>
);
