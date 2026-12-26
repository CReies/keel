import type { Currency } from "../../../api/types/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";

/** What has to be paid of a cutoff, and until when. */
export function Figures({ minimum, total, due, currency }: { minimum: number; total: number; due: string; currency: Currency }) {
  return (
    <dl className="figures">
      <Pair name="Pago mínimo">
        <Amount value={minimum} currency={currency} />
      </Pair>
      <Pair name="Pago total">
        <Amount value={total} currency={currency} />
      </Pair>
      <Pair name="Fecha límite">
        <Day date={due} />
      </Pair>
    </dl>
  );
}
