import type { CdtTerms } from "../../../api/types/CdtTerms";
import type { CdtView } from "../../../api/types/CdtView";
import type { Currency } from "../../../api/types/Currency";
import { relativeDay, shortDate, today } from "../../../shared/lib/dates.ts";
import { formatDecimal } from "../../../shared/lib/decimal.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { cdtPath, PAYOUT_NAME } from "../model/investments.ts";
import { Line } from "./Line.tsx";

type Props = { cdt: CdtView; currency: Currency };

/** What it is worth today or, once it ended, what it gave. */
export function Headline({ cdt, currency }: Props) {
  const { terms: t, closing } = cdt;
  if (closing) {
    return (
      <>
        <BigFigure className="grand-total" value={closing.amount} currency={currency} />
        <p>
          Recibido el {shortDate(closing.date)}. Ganaste <Amount value={cdt.earned.net} currency={currency} />.
        </p>
        {closing.renewed_into && (
          <p>
            <Link href={cdtPath(closing.renewed_into)}>Se renovó en otro CDT</Link>
          </p>
        )}
      </>
    );
  }
  return (
    <>
      <BigFigure className="grand-total" value={cdt.value} currency={currency} />
      <p>
        Vale hoy, ya descontada la retención. {cdt.status === "matured" ? "Venció" : "Vence"} el {shortDate(t.maturity)}, {relativeDay(t.maturity, today())}.
      </p>
    </>
  );
}

export function Earned({ cdt, currency }: Props) {
  const { terms: t, closing } = cdt;
  return (
    <section aria-labelledby="t-earned">
      <h2 id="t-earned">{closing ? "Lo que fue" : "Ganancia"}</h2>
      <ul className="breakdown">
        {!closing && (
          <>
            <Line name="Intereses hasta hoy" value={cdt.earned.gross} currency={currency} />
            <Line name={`Retención del ${formatDecimal(t.withholding)} %`} value={cdt.earned.net - cdt.earned.gross} currency={currency} />
            <Line name="Llevas ganado" value={cdt.earned.net} currency={currency} strong />
            {cdt.next && <Line name={`Próximo pago, ${shortDate(cdt.next.date)}`} value={cdt.next.interest.net} currency={currency} />}
            <Line name="Recibes al vencer" value={cdt.at_maturity} currency={currency} />
          </>
        )}
        <Line name="Capital" value={t.principal} currency={currency} />
      </ul>
    </section>
  );
}

export const Terms = ({ terms: t }: { terms: CdtTerms }) => (
  <section aria-labelledby="t-terms">
    <h2 id="t-terms">Condiciones</h2>
    <dl className="figures">
      <Figure name="Tasa E.A." value={`${formatDecimal(t.annual)} %`} />
      <Figure name="Abierto" value={shortDate(t.opened)} />
      <Figure name="Paga" value={PAYOUT_NAME[t.payout]} />
      <Figure name="Año de" value={`${t.day_count} días`} />
    </dl>
  </section>
);

const Figure = ({ name, value }: { name: string; value: string }) => (
  <div>
    <dt>{name}</dt>
    <dd>{value}</dd>
  </div>
);
