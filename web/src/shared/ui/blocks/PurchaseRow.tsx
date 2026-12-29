import { formatDecimal } from "../../lib/money/decimal.ts";
import type { Currency } from "../../../api/types/shared/Currency";
import type { PendingPurchase } from "../../../api/types/cards/PendingPurchase";
import { Day } from "../elements/Day.tsx";
import { pluralize } from "../../lib/money/money.ts";
import { Progress } from "../elements/Progress.tsx";
import { Link } from "../elements/Link.tsx";
import { Amount } from "../elements/Amount.tsx";
import { tr } from "../../language/tr.ts";
import { rich } from "../../language/Rich.tsx";

const rateText = (annual: string) => tr("{rate}\u00a0% EA", { rate: formatDecimal(annual) });

/** A purchase in installments: how many are left, how much each one is and when it ends. */
export function PurchaseRow({ purchase: p, currency, card }: { purchase: PendingPurchase; currency: Currency; card?: { id: string; name: string } }) {
  const { installments_left: left } = p;
  const rate = p.annual_rate ? rateText(p.annual_rate) : tr("con interés");
  return (
    <li className="agenda-row">
      <div>{p.description || tr("Compra")}</div>
      <Amount value={p.pending} currency={currency} />
      <Progress value={p.amount - p.pending} of={p.amount} />
      <p className="wide">
        <strong>
          {left ? (
            <>
              {rich(left === 1 ? "Queda {left} de {count} de {amount}" : "Quedan {left} de {count} de {amount}", { left, count: pluralize(p.installments, "cuota"), amount: <Amount value={p.installment} currency={currency} /> })}
            </>
          ) : (
            tr("La última de {count} ya está cobrada", { count: pluralize(p.installments, "cuota") })
          )}
        </strong>
      </p>
      <p className="wide muted">
        {card && (
          <>
            <Link href={`/tarjeta?id=${card.id}`}>{card.name}</Link>,{" "}
          </>
        )}
        <Day date={p.date} />, {p.with_interest ? rate : tr("sin intereses")}.
        {p.interest > 0 && (
          <>
            {" "}{rich("El próximo corte suma {amount} de intereses.", { amount: <Amount value={p.interest} currency={currency} /> })}
          </>
        )}
        {p.billed > 0 && (
          <>
            {" "}
            {rich(left ? "Además debes {amount} ya cobrados." : "Debes {amount} ya cobrados.", { amount: <Amount value={p.billed} currency={currency} /> })}
          </>
        )}
        {p.ends && <>{" "}{rich("La última se paga hasta el {date}.", { date: <Day date={p.ends} /> })}</>}
      </p>
    </li>
  );
}
