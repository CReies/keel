import type { Currency } from "../../../api/types/Currency";
import type { ExchangeRate } from "../../../api/types/ExchangeRate";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { rateText } from "../model/investments.ts";
import { ofCurrency } from "../../../shared/lib/currencies.ts";

type Props = { currency: Currency; rate: ExchangeRate | undefined; onWrite: () => void };

export const RateLine = ({ currency: c, rate: r, onWrite }: Props) => (
  <p>
    {r ? (
      <>
        {rateText(r)}, del <Day date={r.date} />.
      </>
    ) : (
      `Falta la tasa ${ofCurrency(c)}.`
    )}{" "}
    <button type="button" className="link" onClick={onWrite}>
      Escribir la {ofCurrency(c)}
    </button>
    {r?.stale && <span className="stale muted"> La fuente no respondió la última vez.</span>}
  </p>
);
