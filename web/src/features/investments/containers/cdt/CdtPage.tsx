import { useState } from "react";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { InvestmentAccount } from "../../../../api/types/investments/InvestmentAccount";
import { useSearch } from "../../../../shared/lib/route.ts";
import { Failure, Loading, Missing } from "../../../../shared/ui/blocks/states.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { useInvestments } from "../../facades/investments.ts";
import { cdtPath, investmentPath } from "../../model/investments.ts";
import { Earned, Headline, Terms } from "../../ui/cdt/CdtFigures.tsx";
import { Actions } from "./CdtActions.tsx";
import { CdtSheet } from "./CdtSheet.tsx";
import { Pending } from "./PendingInterest.tsx";
import { ReceiptSheet } from "./ReceiptSheet.tsx";
import { Received } from "./Received.tsx";
import { tr } from "../../../../shared/language/tr.ts";

export function CdtPage() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useInvestments();
  if (q.isPending) return <Loading title={tr("CDT")} />;
  if (q.isError) return <Failure title={tr("CDT")} error={q.error} onRetry={() => void q.refetch()} />;
  const account = q.data.accounts.find((a) => a.cdts.some((c) => c.id === id));
  const cdt = account?.cdts.find((c) => c.id === id);
  if (!account || !cdt) {
    return <Missing title={tr("CDT")} text={tr("Ese CDT no existe.")} href="/inversiones" back={tr("Ver inversiones")} />;
  }
  return <Page key={cdt.id} cdt={cdt} account={account} />;
}

function Page({ cdt, account }: { cdt: CdtView; account: InvestmentAccount }) {
  const [sheet, setSheet] = useState<"edit" | "renew" | "close" | null>(null);
  const close = () => setSheet(null);
  const { currency } = account;
  const matured = cdt.status === "matured";
  const waiting = cdt.pending.length > 0;
  return (
    <>
      <Link className="back" href={investmentPath(account.id)}>
        {account.name}
      </Link>
      <header className="head">
        <h1>{cdt.name}</h1>
        {!cdt.closing && (
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            {tr("Editar")}
          </button>
        )}
      </header>
      <Headline cdt={cdt} currency={currency} />
      {cdt.renewed_from && (
        <p>
          <Link href={cdtPath(cdt.renewed_from)}>{tr("Viene de un CDT anterior")}</Link>
        </p>
      )}
      <div className="reconciliation card-detail">
        <div>
          <Pending cdt={cdt} currency={currency} />
          <Earned cdt={cdt} currency={currency} />
          <Actions cdt={cdt} back={investmentPath(account.id)} onOpen={setSheet} />
          {matured && waiting && <p className="help">{tr("Registra primero los intereses pendientes.")}</p>}
        </div>
        <div>
          <Terms terms={cdt.terms} />
          {cdt.received.length > 0 && (
            <section aria-labelledby="t-received">
              <h2 id="t-received">{tr("Intereses recibidos")}</h2>
              <ul className="breakdown">
                {cdt.received.map((r) => (
                  <Received key={r.date} cdt={cdt} received={r} currency={currency} />
                ))}
              </ul>
            </section>
          )}
        </div>
      </div>
      <CdtSheet cdt={cdt} mode="edit" open={sheet === "edit"} onClose={close} />
      <CdtSheet cdt={cdt} mode="renew" open={sheet === "renew"} onClose={close} />
      <ReceiptSheet cdt={cdt} currency={currency} open={sheet === "close"} onClose={close} />
    </>
  );
}
