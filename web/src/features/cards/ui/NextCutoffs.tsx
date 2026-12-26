import type { Bill } from "../../../api/types/Bill";
import type { Currency } from "../../../api/types/Currency";
import type { LaterCutoff } from "../../../api/types/LaterCutoff";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { BreakdownList } from "./BreakdownList.tsx";
import { Figures } from "./Figures.tsx";

/** The cutoffs that have not closed, if only the minimum is paid. */
export const NextCutoffs = ({ next, later, currency }: { next: Bill; later: LaterCutoff[]; currency: Currency }) => (
  <section aria-labelledby="t-next">
    <h2 id="t-next">Próximo corte, <Day date={next.cutoff} /></h2>
    <p className="muted">Con lo comprado hasta hoy y si pagas el mínimo a tiempo.</p>
    <Figures minimum={next.minimum} total={next.total} due={next.due} currency={currency} />
    <BreakdownList breakdown={next.breakdown} currency={currency} />
    {later.length > 0 && (
      <details>
        <summary>Los cortes siguientes ({later.length})</summary>
        <dl className="breakdown">
          {later.map((l) => (
            <Pair
              key={l.cutoff}
              name={
                <>
                  <Day date={l.cutoff} />
                  {l.interest > 0 && <span className="muted">, con <Amount value={l.interest} currency={currency} /> de intereses</span>}
                </>
              }
            >
              <Amount value={l.minimum} currency={currency} />
            </Pair>
          ))}
        </dl>
      </details>
    )}
  </section>
);
