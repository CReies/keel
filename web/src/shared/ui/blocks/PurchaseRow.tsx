import { formatDecimal } from "../../lib/decimal.ts";
import type { Currency } from "../../../api/types/Currency";
import type { PendingPurchase } from "../../../api/types/PendingPurchase";
import { Day } from "../elements/Day.tsx";
import { pluralize } from "../../lib/money.ts";
import { Progress } from "../elements/Progress.tsx";
import { Link } from "../elements/Link.tsx";
import { Amount } from "../elements/Amount.tsx";

const rateText = (annual: string) => `${formatDecimal(annual)}\u00a0% EA`;

/** A purchase in installments: how many are left, how much each one is and when it ends. */
export function PurchaseRow({ purchase: p, currency, card }: { purchase: PendingPurchase; currency: Currency; card?: { id: string; name: string } }) {
  const { installments_left: left } = p;
  const rate = p.annual_rate ? rateText(p.annual_rate) : "con interés";
  return (
    <li className="agenda-row">
      <div>{p.description || "Compra"}</div>
      <Amount value={p.pending} currency={currency} />
      <Progress value={p.amount - p.pending} of={p.amount} />
      <p className="wide">
        <strong>
          {left ? (
            <>
              {left === 1 ? "Queda" : "Quedan"} {left} de {pluralize(p.installments, "cuota")} de <Amount value={p.installment} currency={currency} />
            </>
          ) : (
            `La última de ${pluralize(p.installments, "cuota")} ya está cobrada`
          )}
        </strong>
      </p>
      <p className="wide muted">
        {card && (
          <>
            <Link href={`/tarjeta?id=${card.id}`}>{card.name}</Link>,{" "}
          </>
        )}
        <Day date={p.date} />, {p.with_interest ? rate : "sin intereses"}.
        {p.interest > 0 && (
          <>
            {" "}
            El próximo corte suma <Amount value={p.interest} currency={currency} /> de intereses.
          </>
        )}
        {p.billed > 0 && (
          <>
            {" "}
            {left ? "Además debes" : "Debes"} <Amount value={p.billed} currency={currency} /> ya cobrados.
          </>
        )}
        {p.ends && <> La última se paga hasta el <Day date={p.ends} />.</>}
      </p>
    </li>
  );
}
