import type { ReactNode } from "react";
import type { Currency } from "../../../api/types/Currency";
import type { Simulation } from "../../../api/types/Simulation";
import { pluralize } from "../../../shared/lib/money.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { missingText } from "../model/cards.ts";

export function SimulationResult({ simulation: s, currency }: { simulation: Simulation; currency: Currency }) {
  const saved = s.future_interest_with_minimum - s.future_interest;
  const sooner = s.cutoffs_left_with_minimum - s.cutoffs_left;
  const missing = missingText(s.missing_rates);
  return (
    <>
      {s.shortfall > 0 ? (
        <p className="error">
          Te faltan <Amount value={s.shortfall} currency={currency} /> para el mínimo.{" "}
          {s.covers_alternative ? "Alcanza el pago alternativo: no hay mora." : "Lo que falte queda en mora."}
        </p>
      ) : (
        <p className="matches">{s.minimum_pending > 0 ? "Cubre el mínimo." : "No había mínimo pendiente."}</p>
      )}
      <dl className="breakdown">
        {s.prepaid > 0 && <Line name="Abona a cuotas futuras" value={s.prepaid} currency={currency} />}
        {s.credit > 0 && <Line name="Queda a favor" value={s.credit} currency={currency} />}
        {s.late_interest > 0 && <Line name="Mora en el próximo corte" value={s.late_interest} currency={currency} />}
        <Line name="Deuda después del pago" value={s.debt_after} currency={currency} />
        {s.next && <Line name={<>Mínimo del <Day date={s.next.cutoff} /></>} value={s.next.minimum} currency={currency} />}
        <Line name="Intereses hasta terminar" value={s.future_interest} currency={currency} />
      </dl>
      <p className="muted">
        {s.cutoffs_left ? `Terminas de pagar en ${pluralize(s.cutoffs_left, "corte")}.` : "No queda nada por cobrar."}
        {(saved > 0 || sooner > 0) && " Frente a pagar solo el mínimo,"}
        {saved > 0 && <> ahorras <Amount value={saved} currency={currency} /> de intereses</>}
        {saved > 0 && sooner > 0 && " y"}
        {sooner > 0 && ` terminas ${pluralize(sooner, "corte")} antes`}
        {(saved > 0 || sooner > 0) && "."}
      </p>
      {missing && <p className="help">{missing}</p>}
    </>
  );
}

const Line = ({ name, value, currency }: { name: ReactNode; value: number; currency: Currency }) => (
  <Pair name={name}>
    <Amount value={value} currency={currency} />
  </Pair>
);
