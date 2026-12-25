import type { Currency } from "../../../api/types/Currency";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";

/** What has to be paid of a cutoff, and until when. */
export function Figures({ minimum, total, due, currency }: { minimum: number; total: number; due: string; currency: Currency }) {
  return (
    <dl className="figures">
      <div>
        <dt>Pago mínimo</dt>
        <dd>
          <Amount value={minimum} currency={currency} />
        </dd>
      </div>
      <div>
        <dt>Pago total</dt>
        <dd>
          <Amount value={total} currency={currency} />
        </dd>
      </div>
      <div>
        <dt>Fecha límite</dt>
        <dd>{shortDate(due)}</dd>
      </div>
    </dl>
  );
}
