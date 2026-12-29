import type { Currency } from "../../../../api/types/shared/Currency";
import type { ExchangeRate } from "../../../../api/types/investments/ExchangeRate";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { rateText } from "../../model/investments.ts";
import { ofCurrency } from "../../../../shared/lib/money/currencies.ts";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

type Props = { currency: Currency; rate: ExchangeRate | undefined; onWrite: () => void };

export const RateLine = ({ currency: c, rate: r, onWrite }: Props) => (
  <p>
    {r ? (
      <>
        {rich("{rateText}, del {date}.", { rateText: rateText(r), date: <Day date={r.date} /> })}
      </>
    ) : (
      tr("Falta la tasa {ofCurrency}.", { ofCurrency: ofCurrency(c) })
    )}{" "}
    <button type="button" className="link" onClick={onWrite}>
      {tr("Escribir la {ofCurrency}", { ofCurrency: ofCurrency(c) })}
    </button>
    {r?.stale && <span className="stale muted">{" "}{tr("La fuente no respondió la última vez.")}</span>}
  </p>
);
