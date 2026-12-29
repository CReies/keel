import { useState } from "react";
import type { AssetDetail } from "../../../../api/types/investments/AssetDetail";
import type { OperationKind } from "../../../../api/types/investments/OperationKind";
import type { OperationView } from "../../../../api/types/investments/OperationView";
import { navigate, useSearch } from "../../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../../shared/lib/toasts.ts";
import { DeleteButton } from "../../../../shared/ui/blocks/DeleteButton.tsx";
import { Failure, Loading } from "../../../../shared/ui/blocks/states.tsx";
import { BigFigure } from "../../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useDeleteAsset } from "../../facades/assets.ts";
import { useAsset } from "../../facades/investments.ts";
import { investmentPath, OPERATION_NAME } from "../../model/investments.ts";
import { AssetFigures, PriceNote } from "../../ui/asset/AssetFigures.tsx";
import { Operations } from "../../ui/asset/Operations.tsx";
import { AssetSheet } from "./AssetSheet.tsx";
import { OperationSheet } from "./OperationSheet.tsx";
import { TypedPrice } from "../prices/TypedPrice.tsx";
import { PriceSheet } from "../prices/ValueSheets.tsx";
import { signOf } from "../../../../shared/lib/money/currencies.ts";
import { tr } from "../../../../shared/language/tr.ts";

export function AssetPage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useAsset(id);
  if (q.isPending) return <Loading title={tr("Inversión")} />;
  if (q.isError) return <Failure title={tr("Inversión")} error={q.error} onRetry={() => void q.refetch()} />;
  return <Page key={id} detail={q.data} />;
}

function Page({ detail }: { detail: AssetDetail }) {
  const { asset: a, operations, prices } = detail;
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "price" | "operation" | null>(null);
  const [current, setCurrent] = useState<{ key: number; kind: OperationKind; operation?: OperationView }>({ key: 0, kind: "buy" });
  const remove = useDeleteAsset(a);
  const names = OPERATION_NAME[a.kind];
  const held = a.units !== "0";
  const operate = (kind: OperationKind, operation?: OperationView) => {
    setCurrent({ key: current.key + 1, kind, ...(operation && { operation }) });
    setSheet("operation");
  };
  const typed = prices.filter((p) => p.source === "manual");
  return (
    <>
      <Link className="back" href={investmentPath(a.account_id)}>
        {accounts.find((x) => x.id === a.account_id)?.name ?? tr("Inversiones")}
      </Link>
      <header className="head">
        <h1>{a.name}</h1>
        <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
          {tr("Editar")}
        </button>
      </header>
      <BigFigure className="grand-total" value={a.value} currency={a.currency} />
      <PriceNote asset={a} />
      <div className="actions">
        <button type="button" className={operations.length ? "button" : "button strong"} onClick={() => operate("buy")}>
          {names.buy}
        </button>
        {held && (
          <button type="button" className="button" onClick={() => operate("sell")}>
            {names.sell}
          </button>
        )}
        {operations.length > 0 && (
          <button type="button" className="button" onClick={() => operate("dividend")}>
            {names.dividend}
          </button>
        )}
        <button type="button" className="button quiet" onClick={() => setSheet("price")}>
          {tr("Escribir precio")}
        </button>
      </div>
      <div className="reconciliation card-detail">
        <AssetFigures asset={a} />
        <div>
          <Operations asset={a} list={operations} onEdit={(o) => operate(o.kind, o)} />
          {typed.length > 0 && (
            <section aria-labelledby="t-prices">
              <h2 id="t-prices">{tr("Precios escritos a mano")}</h2>
              <ul className="breakdown">
                {typed.map((p) => (
                  <TypedPrice key={p.date} asset={a.id} price={p} symbol={signOf(a.currency)} />
                ))}
              </ul>
            </section>
          )}
          {!operations.length && (
            <DeleteButton
              name={a.name}
              pending={remove.isPending}
              onConfirm={() =>
                // The page is gone once it refreshes: this hangs from the promise, which outlives it.
                void remove.mutateAsync(undefined).then(() => {
                  navigate(investmentPath(a.account_id), { replace: true });
                  notify(`${a.name} eliminado`);
                }, notifyError)
              }
            />
          )}
        </div>
      </div>
      <AssetSheet asset={a} open={sheet === "edit"} onClose={() => setSheet(null)} />
      <PriceSheet asset={a} open={sheet === "price"} onClose={() => setSheet(null)} />
      <OperationSheet key={current.key} detail={detail} kind={current.kind} operation={current.operation} open={sheet === "operation"} onClose={() => setSheet(null)} />
    </>
  );
}
