import { useState } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import type { PendingPurchase } from "../../../api/types/cards/PendingPurchase";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { tr } from "../../../shared/language/tr.ts";

const SHOWN = 8;

export function Purchases({ list, currency, none }: { list: PendingPurchase[]; currency: Currency; none: string }) {
  const [all, setAll] = useState(false);
  if (!list.length) return <p className="muted">{none}</p>;
  return (
    <>
      <ul>
        {(all ? list : list.slice(0, SHOWN)).map((p) => (
          <PurchaseRow key={p.transaction_id} purchase={p} currency={currency} />
        ))}
      </ul>
      {list.length > SHOWN && (
        <button type="button" className="button quiet" onClick={() => setAll(!all)}>
          {all ? tr("Ver menos") : tr("Ver las {length} compras", { length: list.length })}
        </button>
      )}
    </>
  );
}

type RowProps = { purchase: PendingPurchase; currency: Currency };

const PurchaseRow = ({ purchase: p, currency }: RowProps) => (
  <li className="line">
    <span>
      {p.description || tr("Compra")}
      <span className="status muted">
        <Day date={p.date} />
      </span>
    </span>
    <Amount value={p.pending} currency={currency} />
  </li>
);
