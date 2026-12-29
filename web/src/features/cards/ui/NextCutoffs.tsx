import type { Bill } from "../../../api/types/cards/Bill";
import type { Currency } from "../../../api/types/shared/Currency";
import type { LaterCutoff } from "../../../api/types/cards/LaterCutoff";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { BreakdownList } from "./BreakdownList.tsx";
import { Figures } from "./Figures.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** The cutoffs that have not closed, if only the minimum is paid. */
export const NextCutoffs = ({ next, later, currency }: { next: Bill; later: LaterCutoff[]; currency: Currency }) => (
  <section aria-labelledby="t-next">
    <h2 id="t-next">{rich("Próximo corte, {date}", { date: <Day date={next.cutoff} /> })}</h2>
    <p className="muted">{tr("Con lo comprado hasta hoy y si pagas el mínimo a tiempo.")}</p>
    <Figures minimum={next.minimum} total={next.total} due={next.due} currency={currency} />
    <BreakdownList breakdown={next.breakdown} currency={currency} />
    {later.length > 0 && (
      <details>
        <summary>{tr("Los cortes siguientes ({length})", { length: later.length })}</summary>
        <dl className="breakdown">
          {later.map((l) => (
            <Pair
              key={l.cutoff}
              name={
                <>
                  <Day date={l.cutoff} />
                  {l.interest > 0 && <span className="muted">{rich(", con {amount} de intereses", { amount: <Amount value={l.interest} currency={currency} /> })}</span>}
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
