import type { Currency } from "../../../../api/types/shared/Currency";
import { useState } from "react";
import type { Portfolio } from "../../../../api/types/investments/Portfolio";
import { notify, notifyError } from "../../../../shared/lib/toasts.ts";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useRefreshPrices } from "../../facades/rates.ts";
import { RateLine } from "../../ui/prices/RateLine.tsx";
import { Sources } from "../../ui/prices/Sources.tsx";
import { RateSheet } from "./ValueSheets.tsx";
import { sortCurrencies } from "../../../../shared/lib/money/currencies.ts";
import { isLocal } from "../../../../shared/lib/edition.ts";
import { mainCurrency } from "../../../../shared/lib/region.ts";
import { tr } from "../../../../shared/language/tr.ts";

/** The rates and prices that everything is worth with. */
export function Prices({ portfolio }: { portfolio: Portfolio }) {
  const refresh = useRefreshPrices();
  const [rate, setRate] = useState<Currency>();
  const [writing, setWriting] = useState(false);
  const { data: accounts = [] } = useAccounts();
  const foreign = sortCurrencies(accounts.filter((a) => !a.archived && a.currency !== mainCurrency()).map((a) => a.currency));
  const updates = foreign.length > 0 || portfolio.accounts.some((a) => a.assets.some((x) => x.fund_code ?? x.quote));
  if (!foreign.length && !updates) return null;
  const isTrm = (c: Currency) => c === "USD" && mainCurrency() === "COP";
  const official = foreign.some(isTrm) || portfolio.accounts.some((a) => a.assets.some((x) => x.fund_code));
  const others = foreign.some((c) => !isTrm(c));
  return (
    <section className="holding" aria-labelledby="t-prices">
      <h2 id="t-prices">{tr("Precios")}</h2>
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
      {updates && !isLocal && (
        <div className="actions">
          <button
            type="button"
            className="button"
            disabled={refresh.isPending}
            onClick={() =>
              refresh.mutate(undefined, {
                onError: notifyError,
                onSuccess: (ok) => notify(ok ? tr("Precios al día") : tr("Una fuente no respondió. Se conservan los últimos precios.")),
              })
            }
          >
            {refresh.isPending ? tr("Actualizando…") : tr("Actualizar precios")}
          </button>
        </div>
      )}
      {!isLocal && (official || others) && <Sources official={official} others={others} />}
      {rate && <RateSheet currency={rate} open={writing} onClose={() => setWriting(false)} />}
    </section>
  );
}
