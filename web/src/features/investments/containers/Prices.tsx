import { useState } from "react";
import type { Portfolio } from "../../../api/types/Portfolio";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useRefreshPrices } from "../facades/rates.ts";
import { RateLine } from "../ui/RateLine.tsx";
import { RateSheet } from "./ValueSheets.tsx";

/** The rates and prices that everything is worth with. */
export function Prices({ portfolio }: { portfolio: Portfolio }) {
  const refresh = useRefreshPrices();
  const [rate, setRate] = useState<"USD" | "EUR">("USD");
  const [writing, setWriting] = useState(false);
  const { data: accounts = [] } = useAccounts();
  const foreign = (["USD", "EUR"] as const).filter((c) => accounts.some((a) => a.currency === c && !a.archived));
  const updates = foreign.includes("USD") || portfolio.accounts.some((a) => a.assets.some((x) => x.fund_code));
  if (!foreign.length && !updates) return null;
  return (
    <section className="holding" aria-labelledby="t-prices">
      <h2 id="t-prices">Precios</h2>
      {foreign.map((c) => (
        <RateLine
          key={c}
          currency={c}
          rate={portfolio.rates.find((x) => x.currency === c)}
          onWrite={() => {
            setRate(c);
            setWriting(true);
          }}
        />
      ))}
      {updates && (
        <div className="actions">
          <button
            type="button"
            className="button"
            disabled={refresh.isPending}
            onClick={() =>
              refresh.mutate(undefined, {
                onError: notifyError,
                onSuccess: (ok) => notify(ok ? "Precios al día" : "Una fuente no respondió. Se conservan los últimos precios."),
              })
            }
          >
            {refresh.isPending ? "Actualizando…" : "Actualizar precios"}
          </button>
        </div>
      )}
      <RateSheet currency={rate} open={writing} onClose={() => setWriting(false)} />
    </section>
  );
}
