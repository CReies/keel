import type { AssetView } from "../../../../api/types/investments/AssetView";
import type { OperationView } from "../../../../api/types/investments/OperationView";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { OPERATION_NAME } from "../../model/investments.ts";
import { Units } from "../../../../shared/ui/elements/Units.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { asset: AssetView; list: OperationView[]; onEdit: (o: OperationView) => void };

export const Operations = ({ asset: a, list, onEdit }: Props) => (
  <section aria-labelledby="t-operations">
    <h2 id="t-operations">{tr("Operaciones")}</h2>
    {list.length ? (
      <ul className="breakdown">
        {list.map((o) => (
          <li key={o.id}>
            <span>
              <button type="button" className="link" onClick={() => onEdit(o)}>
                {OPERATION_NAME[a.kind][o.kind]}, <Day date={o.date} />
              </button>
              {o.kind !== "dividend" && <span className="muted"> <Units count={o.units} /></span>}
            </span>
            <Amount value={o.amount} currency={a.currency} />
          </li>
        ))}
      </ul>
    ) : (
      <p className="muted">{tr("Registra lo que compraste, con su fecha y lo que costó.")}</p>
    )}
  </section>
);
