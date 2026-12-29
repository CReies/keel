import type { CdtTerms } from "../../../../api/types/investments/CdtTerms";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { Currency } from "../../../../api/types/shared/Currency";
import { relativeDay, today } from "../../../../shared/lib/dates.ts";
import { formatDecimal } from "../../../../shared/lib/money/decimal.ts";
import { Amount } from "../../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../../shared/ui/elements/BigFigure.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { Pair } from "../../../../shared/ui/elements/Pair.tsx";
import { cdtPath, PAYOUT_NAME } from "../../model/investments.ts";
import { Line } from "../Line.tsx";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

type Props = { cdt: CdtView; currency: Currency };

/** What it is worth today or, once it ended, what it gave. */
export function Headline({ cdt, currency }: Props) {
  const { terms: t, closing } = cdt;
  if (closing) {
    return (
      <>
        <BigFigure className="grand-total" value={closing.amount} currency={currency} />
        <p>
          {rich("Recibido el {date}. Ganaste {amount}.", { date: <Day date={closing.date} />, amount: <Amount value={cdt.earned.net} currency={currency} /> })}
        </p>
        {closing.renewed_into && (
          <p>
            <Link href={cdtPath(closing.renewed_into)}>{tr("Se renovó en otro CDT")}</Link>
          </p>
        )}
      </>
    );
  }
  return (
    <>
      <BigFigure className="grand-total" value={cdt.value} currency={currency} />
      <p>
        {tr("Vale hoy, ya descontada la retención.")}{" "}
        {rich(cdt.status === "matured" ? "Venció el {date}, {when}." : "Vence el {date}, {when}.", { date: <Day date={t.maturity} />, when: relativeDay(t.maturity, today()) })}
      </p>
    </>
  );
}

export function Earned({ cdt, currency }: Props) {
  const { terms: t, closing } = cdt;
  return (
    <section aria-labelledby="t-earned">
      <h2 id="t-earned">{closing ? tr("Lo que fue") : tr("Ganancia")}</h2>
      <dl className="breakdown">
        {!closing && (
          <>
            <Line name={tr("Intereses hasta hoy")} value={cdt.earned.gross} currency={currency} />
            <Line name={tr("Retención del {number} %", { number: formatDecimal(t.withholding) })} value={cdt.earned.net - cdt.earned.gross} currency={currency} />
            <Line name={tr("Llevas ganado")} value={cdt.earned.net} currency={currency} strong />
            {cdt.next && <Line name={<>{rich("Próximo pago, {date}", { date: <Day date={cdt.next.date} /> })}</>} value={cdt.next.interest.net} currency={currency} />}
            <Line name={tr("Recibes al vencer")} value={cdt.at_maturity} currency={currency} />
          </>
        )}
        <Line name={tr("Capital")} value={t.principal} currency={currency} />
      </dl>
    </section>
  );
}

export const Terms = ({ terms: t }: { terms: CdtTerms }) => (
  <section aria-labelledby="t-terms">
    <h2 id="t-terms">{tr("Condiciones")}</h2>
    <dl className="figures">
      <Pair name={tr("Tasa E.A.")}>{`${formatDecimal(t.annual)} %`}</Pair>
      <Pair name={tr("Abierto")}>
        <Day date={t.opened} />
      </Pair>
      <Pair name={tr("Paga")}>{PAYOUT_NAME[t.payout]}</Pair>
      <Pair name={tr("Año de")}>{tr("{day_count} días", { day_count: t.day_count })}</Pair>
    </dl>
  </section>
);
