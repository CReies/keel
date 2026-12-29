import type { ReactNode } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Simulation } from "../../../api/types/cards/Simulation";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { missingText } from "../model/cards.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function SimulationResult({ simulation: s, currency }: { simulation: Simulation; currency: Currency }) {
  const saved = s.future_interest_with_minimum - s.future_interest;
  const sooner = s.cutoffs_left_with_minimum - s.cutoffs_left;
  const missing = missingText(s.missing_rates);
  return (
    <>
      {s.shortfall > 0 ? (
        <p className="error">
          {rich("Te faltan {amount} para el mínimo.", { amount: <Amount value={s.shortfall} currency={currency} /> })}{" "}
          {s.covers_alternative ? tr("Alcanza el pago alternativo: no hay mora.") : tr("Lo que falte queda en mora.")}
        </p>
      ) : (
        <p className="matches">{s.minimum_pending > 0 ? tr("Cubre el mínimo.") : tr("No había mínimo pendiente.")}</p>
      )}
      <dl className="breakdown">
        {s.prepaid > 0 && <Line name={tr("Abona a cuotas futuras")} value={s.prepaid} currency={currency} />}
        {s.credit > 0 && <Line name={tr("Queda a favor")} value={s.credit} currency={currency} />}
        {s.late_interest > 0 && <Line name={tr("Mora en el próximo corte")} value={s.late_interest} currency={currency} />}
        <Line name={tr("Deuda después del pago")} value={s.debt_after} currency={currency} />
        {s.next && <Line name={<>{rich("Mínimo del {date}", { date: <Day date={s.next.cutoff} /> })}</>} value={s.next.minimum} currency={currency} />}
        <Line name={tr("Intereses hasta terminar")} value={s.future_interest} currency={currency} />
      </dl>
      <p className="muted">
        {s.cutoffs_left ? tr("Terminas de pagar en {count}.", { count: pluralize(s.cutoffs_left, "corte") }) : tr("No queda nada por cobrar.")}
        {" "}
        <Better saved={saved} sooner={sooner} currency={currency} />
      </p>
      {missing && <p className="help">{missing}</p>}
    </>
  );
}

/** Compared with paying only the minimum. */
function Better({ saved, sooner, currency }: { saved: number; sooner: number; currency: Currency }) {
  const amount = <Amount value={saved} currency={currency} />;
  const count = pluralize(sooner, "corte");
  if (saved > 0 && sooner > 0) return rich("Frente a pagar solo el mínimo, ahorras {amount} de intereses y terminas {count} antes.", { amount, count });
  if (saved > 0) return rich("Frente a pagar solo el mínimo, ahorras {amount} de intereses.", { amount });
  return sooner > 0 ? tr("Frente a pagar solo el mínimo, terminas {count} antes.", { count }) : null;
}

const Line = ({ name, value, currency }: { name: ReactNode; value: number; currency: Currency }) => (
  <Pair name={name}>
    <Amount value={value} currency={currency} />
  </Pair>
);
