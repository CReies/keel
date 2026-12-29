import { useState } from "react";
import type { InvestmentAccount } from "../../../api/types/investments/InvestmentAccount";
import type { Portfolio } from "../../../api/types/investments/Portfolio";
import { useSearch } from "../../../shared/lib/route.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { useInvestments } from "../facades/investments.ts";
import { AddButtons, type Add, type Addable } from "../ui/AddButtons.tsx";
import { AssetSheet } from "./asset/AssetSheet.tsx";
import { CdtSheet } from "./cdt/CdtSheet.tsx";
import { InvestmentAccountView } from "./InvestmentAccountView.tsx";
import { PortfolioView } from "./PortfolioView.tsx";
import { Prices } from "./prices/Prices.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** Everything invested, or a single account. */
export function Investments() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useInvestments();
  const [adding, setAdding] = useState<Addable | null>(null);
  if (q.isPending) return <Loading title={tr("Inversiones")} />;
  if (q.isError) return <Failure title={tr("Inversiones")} error={q.error} onRetry={() => void q.refetch()} />;
  const one = q.data.accounts.find((a) => a.id === id);
  // The forms stay in the same place when the first one is saved: if they moved, they would start over.
  return (
    <>
      <Holder key={one?.id} portfolio={q.data} one={one} onAdd={setAdding} />
      <CdtSheet mode="add" account={one?.id} open={adding === "cdt"} onClose={() => setAdding(null)} />
      <AssetSheet account={one?.id} kind={adding === "stock" ? "stock" : "fund"} open={adding === "fund" || adding === "stock"} onClose={() => setAdding(null)} />
    </>
  );
}

function Holder({ portfolio, one, onAdd }: { portfolio: Portfolio; one: InvestmentAccount | undefined; onAdd: Add }) {
  if (one) return <InvestmentAccountView account={one} onAdd={onAdd} />;
  return portfolio.accounts.length ? <PortfolioView portfolio={portfolio} onAdd={onAdd} /> : <Empty portfolio={portfolio} onAdd={onAdd} />;
}

/** An account in another currency needs its rate, also without investments. */
function Empty({ portfolio, onAdd }: { portfolio: Portfolio; onAdd: Add }) {
  return (
    <>
      <div className="empty">
        <h1>{tr("Inversiones")}</h1>
        <p>{tr("Agrega tus CDT, fondos y acciones para ver cuánto valen hoy y cuánto han ganado.")}</p>
        <AddButtons onAdd={onAdd} strong />
      </div>
      <Prices portfolio={portfolio} />
    </>
  );
}
