import type { AssetKind } from "../../../api/types/investments/AssetKind";
import type { Currency } from "../../../api/types/shared/Currency";
import type { StatedOperation } from "../../../api/types/investments/StatedOperation";
import type { UnitsComparison } from "../../../api/types/investments/UnitsComparison";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { OPERATION_NAME } from "../../investments/model/investments.ts";
import { Units } from "../../../shared/ui/elements/Units.tsx";
import { cashOf } from "../model/platforms.ts";
import { RowLine } from "./Review.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** "Compra de Demo Corp", with its units and its commission. */
export const OperationLine = ({ o, name, kind, currency }: { o: StatedOperation; name: string; kind: AssetKind; currency: Currency }) => (
  <RowLine row={{ date: o.date, amount: cashOf(o), description: tr("{value} de {name}", { value: OPERATION_NAME[kind][o.kind], name }) }} currency={currency}>
    {o.kind !== "dividend" && (
      <>
        , <Units count={o.units} />
      </>
    )}
    {o.fee > 0 && (
      <>
        {rich(", comisión {amount}", { amount: <Amount value={o.fee} currency={currency} /> })}
      </>
    )}
  </RowLine>
);

/** What the platform says there is of each thing against what Keel gives. */
export function UnitsCompared({ list }: { list: UnitsComparison[] }) {
  if (!list.length) return null;
  const different = list.filter((u) => u.platform !== u.keel);
  if (!different.length) return <p className="matches">{tr("Las unidades coinciden con la plataforma.")}</p>;
  return (
    <div className="mismatches">
      <p className="error">{tr("Las unidades no coinciden con la plataforma.")}</p>
      <ul>
        {different.map((u) => (
          <li key={u.code}>
            {rich("{name}, al {date}: la plataforma dice {units} y Keel, {units2}.", { name: u.name, date: shortDate(u.to), units: <Units count={u.platform} />, units2: <Units count={u.keel} /> })}
          </li>
        ))}
      </ul>
    </div>
  );
}
