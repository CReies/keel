import type { AssetPrice } from "../../../../api/types/investments/AssetPrice";
import type { AssetView } from "../../../../api/types/investments/AssetView";
import { formatDecimal } from "../../../../shared/lib/money/decimal.ts";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { Line } from "../Line.tsx";
import { Units } from "../../../../shared/ui/elements/Units.tsx";
import { currencyName, signOf, theCurrency } from "../../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../../shared/lib/region.ts";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

const SOURCE: Record<AssetPrice["source"], string> = { manual: tr("escrito a mano"), official: tr("publicado"), operation: tr("de tu última operación") };

/** How many units there are and what each one is worth. */
export const PriceNote = ({ asset: a }: { asset: AssetView }) => (
  <>
    {a.units !== "0" && (
      <p>
        {a.price
          ? rich("{units} a {price}, {source} el {date}.", {
              units: <Units count={a.units} />,
              price: `${signOf(a.currency)}\u00a0${formatDecimal(a.price.price)}`,
              source: SOURCE[a.price.source],
              date: <Day date={a.price.date} />,
            })
          : rich("{units}. Sin precio: se muestra lo que costó.", { units: <Units count={a.units} /> })}
      </p>
    )}
    {a.stale && <p className="stale muted">{tr("La fuente no respondió la última vez. Se conserva el último valor.")}</p>}
  </>
);

/** What it has given, in its currency and in the main one. */
export const AssetFigures = ({ asset: a }: { asset: AssetView }) => (
  <section aria-labelledby="t-gain">
    <h2 id="t-gain">{tr("Ganancia")}</h2>
    <dl className="breakdown">
      <Line name={tr("Lo que tienes costó")} value={a.cost} currency={a.currency} />
      <Line name={tr("Ganas si vendes hoy")} value={a.unrealized} currency={a.currency} signed />
      {a.realized !== 0 && <Line name={a.kind === "fund" ? tr("De lo que retiraste") : tr("De lo que vendiste")} value={a.realized} currency={a.currency} signed />}
      {a.dividends !== 0 && <Line name={a.kind === "fund" ? tr("Rendimientos") : tr("Dividendos")} value={a.dividends} currency={a.currency} signed />}
      <Line name={tr("En total")} value={a.gain} currency={a.currency} strong signed />
    </dl>
    {a.local && (
      <>
        <h3>{tr("En {currency}", { currency: currencyName(mainCurrency()) })}</h3>
        <dl className="breakdown">
          <Line name={tr("Por la inversión")} value={a.local.asset} currency={mainCurrency()} signed />
          <Line name={tr("Por {theCurrency}", { theCurrency: theCurrency(a.currency) })} value={a.local.currency} currency={mainCurrency()} signed />
          <Line name={tr("En total")} value={a.local.asset + a.local.currency} currency={mainCurrency()} strong signed />
        </dl>
      </>
    )}
  </section>
);
