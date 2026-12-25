import { useState } from "react";
import type { Currency } from "../../../api/types/Currency";
import type { PendingPurchase } from "../../../api/types/PendingPurchase";
import { pluralize } from "../../../shared/lib/money.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { rateText } from "../model/cards.ts";

const SHOWN = 8;

export function Purchases({ list, currency }: { list: PendingPurchase[]; currency: Currency }) {
  const [all, setAll] = useState(false);
  if (!list.length) return <p className="muted">No debes ninguna compra.</p>;
  return (
    <>
      <ul>
        {(all ? list : list.slice(0, SHOWN)).map((p) => (
          <PurchaseRow key={p.transaction_id} purchase={p} currency={currency} />
        ))}
      </ul>
      {list.length > SHOWN && (
        <button type="button" className="button quiet" onClick={() => setAll(!all)}>
          {all ? "Ver menos" : `Ver las ${list.length} compras`}
        </button>
      )}
    </>
  );
}

type RowProps = { purchase: PendingPurchase; currency: Currency };

const PurchaseRow = ({ purchase: p, currency }: RowProps) => (
  <li className="line">
    <span>
      {p.description || "Compra"}
      <span className="status muted">
        <Day date={p.date} />
        {p.installments > 1 && <Installments purchase={p} currency={currency} />}
        {p.annual_rate && `, ${rateText(p.annual_rate)}`}
      </span>
    </span>
    <Amount value={p.pending} currency={currency} />
  </li>
);

function Installments({ purchase: p, currency }: RowProps) {
  if (!p.installments_left) return ", última cuota ya cobrada";
  return (
    <>
      , {p.installments_left === 1 ? "queda" : "quedan"} {p.installments_left} de {pluralize(p.installments, "cuota")} de <Amount value={p.installment} currency={currency} />
    </>
  );
}
