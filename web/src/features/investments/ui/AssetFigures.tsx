import type { AssetPrice } from "../../../api/types/AssetPrice";
import type { AssetView } from "../../../api/types/AssetView";
import { formatDecimal } from "../../../shared/lib/decimal.ts";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Line } from "./Line.tsx";
import { Units } from "../../../shared/ui/elements/Units.tsx";
import { currencyName, signOf, theCurrency } from "../../../shared/lib/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";

const SOURCE: Record<AssetPrice["source"], string> = { manual: "escrito a mano", official: "publicado", operation: "de tu última operación" };

/** How many units there are and what each one is worth. */
export const PriceNote = ({ asset: a }: { asset: AssetView }) => (
  <>
    {a.units !== "0" && (
      <p>
        <Units count={a.units} />
        {a.price ? (
          <>
            {` a ${signOf(a.currency)}\u00a0${formatDecimal(a.price.price)}, ${SOURCE[a.price.source]} el `}
            <Day date={a.price.date} />.
          </>
        ) : (
          ". Sin precio: se muestra lo que costó."
        )}
      </p>
    )}
    {a.stale && <p className="stale muted">La fuente no respondió la última vez. Se conserva el último valor.</p>}
  </>
);

/** What it has given, in its currency and in the main one. */
export const AssetFigures = ({ asset: a }: { asset: AssetView }) => (
  <section aria-labelledby="t-gain">
    <h2 id="t-gain">Ganancia</h2>
    <dl className="breakdown">
      <Line name="Lo que tienes costó" value={a.cost} currency={a.currency} />
      <Line name="Ganas si vendes hoy" value={a.unrealized} currency={a.currency} signed />
      {a.realized !== 0 && <Line name={a.kind === "fund" ? "De lo que retiraste" : "De lo que vendiste"} value={a.realized} currency={a.currency} signed />}
      {a.dividends !== 0 && <Line name={a.kind === "fund" ? "Rendimientos" : "Dividendos"} value={a.dividends} currency={a.currency} signed />}
      <Line name="En total" value={a.gain} currency={a.currency} strong signed />
    </dl>
    {a.local && (
      <>
        <h3>En {currencyName(mainCurrency())}</h3>
        <dl className="breakdown">
          <Line name="Por la inversión" value={a.local.asset} currency={mainCurrency()} signed />
          <Line name={`Por ${theCurrency(a.currency)}`} value={a.local.currency} currency={mainCurrency()} signed />
          <Line name="En total" value={a.local.asset + a.local.currency} currency={mainCurrency()} strong signed />
        </dl>
      </>
    )}
  </section>
);
