import type { Category } from "../../../api/types/categories/Category";
import type { Currency } from "../../../api/types/shared/Currency";
import type { CurrencyBudget } from "../../../api/types/budgets/CurrencyBudget";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { perDay, sortLines, type BudgetRow } from "../model/budgets.ts";
import { currencyName } from "../../../shared/lib/money/currencies.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

type Props = { budget: CurrencyBudget; daysLeft: number; categories: Category[]; onEdit: (l: BudgetRow) => void };

/** How much is left of everything budgeted in a currency, and of each category. */
export function CurrencyBudgets({ budget: b, daysLeft, categories, onEdit }: Props) {
  const left = b.limit - b.spent;
  const daily = perDay(left, daysLeft);
  return (
    <section className="invested" aria-label={tr("Presupuestos en {currency}", { currency: currencyName(b.currency) })}>
      <BigFigure className="grand-total" value={Math.abs(left)} currency={b.currency} />
      <p>
        {left < 0 ? tr("Es lo que te pasaste.") : tr("Es lo que te queda.")}{" "}
        {rich("Has gastado {amount} de {limit}.", { amount: <Amount value={b.spent} currency={b.currency} />, limit: <Amount value={b.limit} currency={b.currency} /> })}
        {daily > 0 && (
          <>
            {" "}{rich("Son {amount} al día hasta fin de mes.", { amount: <Amount value={daily} currency={b.currency} /> })}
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
          <span>{tr("Gastado en lo que no tiene presupuesto")}</span>
          <Amount value={b.outside} currency={b.currency} />
        </p>
      )}
    </section>
  );
}

const Row = ({ row: l, currency, onEdit }: { row: BudgetRow; currency: Currency; onEdit: Props["onEdit"] }) => (
  <li className={l.inside ? "agenda-row inside" : "agenda-row"}>
    <div>
      <button type="button" className="link" aria-label={tr("Editar el presupuesto de {name}", { name: l.name })} onClick={() => onEdit(l)}>
        {l.name}
      </button>
    </div>
    <span>
      <Amount value={l.spent} currency={currency} /> <span className="muted">{rich("de {amount}", { amount: <Amount value={l.limit} currency={currency} /> })}</span>
    </span>
    <Progress value={l.spent} of={l.limit} over={l.spent > l.limit} />
    <p className={l.spent > l.limit ? "error wide" : "muted wide"}>
      {rich(l.spent > l.limit ? "Te pasaste por {amount}" : "Quedan {amount}", { amount: <Amount value={Math.abs(l.limit - l.spent)} currency={currency} /> })}
    </p>
  </li>
);
