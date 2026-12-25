import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useAsset } from "../features/investments/facades/investments.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { AssetDetail } from "../api/types/AssetDetail";
import type { AssetPrice } from "../api/types/AssetPrice";
import type { OperationKind } from "../api/types/OperationKind";
import type { OperationView } from "../api/types/OperationView";
import { shortDate } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../shared/lib/route.ts";
import { useAmountVisibility } from "../shared/lib/amounts.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { AssetSheet, OperationSheet, PriceSheet } from "./AssetSheets.tsx";
import { DeleteButton } from "../shared/ui/blocks/DeleteButton.tsx";
import { Row } from "./CdtPage.tsx";
import { OPERATION_NAME, investmentPath } from "./model.ts";
import { formatDecimal } from "../shared/lib/decimal.ts";

export function AssetPage() {
  const id = new URLSearchParams(useSearch()).get("id") ?? "";
  const q = useAsset(id);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return <Page key={id} detail={q.data} />;
}

const SYMBOL = { COP: "$", USD: "US$", EUR: "€" };
const SOURCE: Record<AssetPrice["source"], string> = { manual: "escrito a mano", official: "publicado", operation: "de tu última operación" };

function Page({ detail }: { detail: AssetDetail }) {
  const { asset: a, operations, prices } = detail;
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "price" | "operation" | null>(null);
  const [current, setCurrent] = useState<{ key: number; kind: OperationKind; operation?: OperationView }>({ key: 0, kind: "buy" });
  const remove = useWrite(() => request<null>("DELETE", `/assets/${a.id}?version=${a.version}`));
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
        {accounts.find((x) => x.id === a.account_id)?.name ?? "Inversiones"}
      </Link>
      <header className="head">
        <h1>{a.name}</h1>
        <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
          Editar
        </button>
      </header>
      <BigFigure className="grand-total" value={a.value} currency={a.currency} />
      {held && (
        <p>
          <Units count={a.units} />
          {a.price ? ` a ${SYMBOL[a.currency]}\u00a0${formatDecimal(a.price.price)}, ${SOURCE[a.price.source]} el ${shortDate(a.price.date)}.` : ". Sin precio: se muestra lo que costó."}
        </p>
      )}
      {a.stale && <p className="stale muted">La fuente no respondió la última vez. Se conserva el último valor.</p>}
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
          Escribir precio
        </button>
      </div>
      <div className="reconciliation card-detail">
        <section aria-labelledby="t-gain">
          <h2 id="t-gain">Ganancia</h2>
          <ul className="breakdown">
            <Row name="Lo que tienes costó" value={a.cost} account={a} />
            <Row name="Ganas si vendes hoy" value={a.unrealized} account={a} signed />
            {a.realized !== 0 && <Row name={a.kind === "fund" ? "De lo que retiraste" : "De lo que vendiste"} value={a.realized} account={a} signed />}
            {a.dividends !== 0 && <Row name={a.kind === "fund" ? "Rendimientos" : "Dividendos"} value={a.dividends} account={a} signed />}
            <Row name="En total" value={a.gain} account={a} strong signed />
          </ul>
          {a.local && (
            <>
              <h3>En pesos</h3>
              <ul className="breakdown">
                <Row name="Por la inversión" value={a.local.asset} account={PESOS} signed />
                <Row name={a.currency === "USD" ? "Por el dólar" : "Por el euro"} value={a.local.currency} account={PESOS} signed />
                <Row name="En total" value={a.local.asset + a.local.currency} account={PESOS} strong signed />
              </ul>
            </>
          )}
        </section>
        <div>
          <section aria-labelledby="t-operations">
            <h2 id="t-operations">Operaciones</h2>
            {operations.length ? (
              <ul className="breakdown">
                {operations.map((o) => (
                  <li key={o.id}>
                    <span>
                      <button type="button" className="link" onClick={() => operate(o.kind, o)}>
                        {names[o.kind]}, {shortDate(o.date)}
                      </button>
                      {o.kind !== "dividend" && <span className="muted"> <Units count={o.units} /></span>}
                    </span>
                    <Amount value={o.amount} currency={a.currency} />
                  </li>
                ))}
              </ul>
            ) : (
              <p className="muted">Registra lo que compraste, con su fecha y lo que costó.</p>
            )}
          </section>
          {typed.length > 0 && (
            <section aria-labelledby="t-prices">
              <h2 id="t-prices">Precios escritos a mano</h2>
              <ul className="breakdown">
                {typed.map((p) => (
                  <TypedPrice key={p.date} asset={a.id} price={p} symbol={SYMBOL[a.currency]} />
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

/** With the price next to them they would tell the amount: they are hidden with it. */
function Units({ count }: { count: string }) {
  const hidden = useAmountVisibility() === "hidden";
  return hidden ? "Unidades ocultas" : `${formatDecimal(count)} ${count === "1" ? "unidad" : "unidades"}`;
}

const PESOS = { currency: "COP" } as const;

function TypedPrice({ asset, price: p, symbol }: { asset: string; price: AssetPrice; symbol: string }) {
  const remove = useWrite(() => request<AssetDetail>("DELETE", `/assets/${asset}/prices/${p.date}`));
  return (
    <li>
      <span>{shortDate(p.date)}</span>
      <span>
        {`${symbol}\u00a0${formatDecimal(p.price)}`}
      </span>
      <button type="button" className="button quiet" disabled={remove.isPending} aria-label={`Quitar el precio del ${shortDate(p.date)}`} onClick={() => remove.mutate(undefined, { onError: notifyError })}>
        Quitar
      </button>
    </li>
  );
}
