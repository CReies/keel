import type { ExchangeRate } from "../../../api/types/ExchangeRate";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { rateText } from "../model/investments.ts";

type Props = { currency: "USD" | "EUR"; rate: ExchangeRate | undefined; onWrite: () => void };

const OF = { USD: "del dólar", EUR: "del euro" };

export const RateLine = ({ currency: c, rate: r, onWrite }: Props) => (
  <p>
    {r ? (
      <>
        {rateText(r)}, del <Day date={r.date} />.
      </>
    ) : (
      `Falta la tasa ${OF[c]}.`
    )}{" "}
    <button type="button" className="link" onClick={onWrite}>
      Escribir la {OF[c]}
    </button>
    {r?.stale && <span className="stale muted"> La fuente no respondió la última vez.</span>}
  </p>
);
