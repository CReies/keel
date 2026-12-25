import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useInvestments } from "../features/investments/facades/investments.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { InvestmentAccount } from "../api/types/InvestmentAccount";
import type { Portfolio } from "../api/types/Portfolio";
import { AccountSheet } from "../accounts/Accounts.tsx";
import { shortDate, today, relativeDay } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { useSearch } from "../shared/lib/route.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { transactionsPath } from "../transactions/model.ts";
import { AssetSheet, CashSheet, RateSheet } from "./AssetSheets.tsx";
import { CdtSheet } from "./CdtSheets.tsx";
import { assetPath, cdtPath, investmentPath, percentText, rateText } from "./model.ts";

/** Everything invested, or a single account. */
export function Investments() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useInvestments();
  const [adding, setAdding] = useState<"cdt" | "asset" | null>(null);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const one = q.data.accounts.find((a) => a.id === id);
  // The forms stay in the same place when the first one is saved: if they moved, they would start over.
  return (
    <>
      {one ? <One key={one.id} account={one} onAdd={setAdding} /> : q.data.accounts.length ? <All portfolio={q.data} onAdd={setAdding} /> : <Empty onAdd={setAdding} />}
      <CdtSheet account={one?.id} open={adding === "cdt"} onClose={() => setAdding(null)} />
      <AssetSheet account={one?.id} open={adding === "asset"} onClose={() => setAdding(null)} />
    </>
  );
}

type Add = (what: "cdt" | "asset") => void;

const AddButtons = ({ onAdd, strong = false }: { onAdd: Add; strong?: boolean }) => (
  <div className="actions">
    <button type="button" className={strong ? "button strong" : "button"} onClick={() => onAdd("cdt")}>
      Agregar CDT
    </button>
    <button type="button" className="button" onClick={() => onAdd("asset")}>
      Agregar fondo o acción
    </button>
  </div>
);

function Empty({ onAdd }: { onAdd: Add }) {
  return (
    <div className="empty">
      <h1>Inversiones</h1>
      <p>Agrega tus CDT, fondos y acciones para ver cuánto valen hoy y cuánto han ganado.</p>
      <AddButtons onAdd={onAdd} strong />
    </div>
  );
}

function All({ portfolio, onAdd }: { portfolio: Portfolio; onAdd: Add }) {
  const refresh = useWrite(() => request<boolean>("POST", "/prices/refresh"));
  const [rate, setRate] = useState<"USD" | "EUR">("USD");
  const [writing, setWriting] = useState(false);
  const { data: accounts = [] } = useAccounts();
  const foreign = (["USD", "EUR"] as const).filter((c) => accounts.some((a) => a.currency === c && !a.archived));
  const updates = foreign.includes("USD") || portfolio.accounts.some((a) => a.assets.some((x) => x.fund_code));
  return (
    <>
      <header className="head">
        <h1>Inversiones</h1>
      </header>
      {portfolio.totals.map((t) => (
        <div key={t.currency} className="invested">
          <BigFigure className="grand-total" value={t.value} currency={t.currency} />
          <Gain gain={t.gain} value={t.value} currency={t.currency} />
        </div>
      ))}
      <AddButtons onAdd={onAdd} />
      {portfolio.accounts.map((a) => (
        <section key={a.id} className="holding" aria-labelledby={`t-${a.id}`}>
          <header className="head">
            <h2 id={`t-${a.id}`}>{a.name}</h2>
            <Link className="button quiet" href={investmentPath(a.id)} aria-label={`Ver ${a.name}`}>
              Ver
            </Link>
          </header>
          <Holdings account={a} />
        </section>
      ))}
      {(foreign.length > 0 || updates) && (
        <section className="holding" aria-labelledby="t-prices">
          <h2 id="t-prices">Precios</h2>
          {foreign.map((c) => {
            const r = portfolio.rates.find((x) => x.currency === c);
            return (
              <p key={c}>
                {r ? `${rateText(r)}, del ${shortDate(r.date)}.` : `Falta la tasa ${c === "USD" ? "del dólar" : "del euro"}.`}{" "}
                <button
                  type="button"
                  className="link"
                  onClick={() => {
                    setRate(c);
                    setWriting(true);
                  }}
                >
                  Escribir {c === "USD" ? "la del dólar" : "la del euro"}
                </button>
                {r?.stale && <span className="stale muted"> La fuente no respondió la última vez.</span>}
              </p>
            );
          })}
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
      )}
    </>
  );
}

function Gain({ gain, value, currency }: { gain: number; value: number; currency: InvestmentAccount["currency"] }) {
  if (!gain) return null;
  const percent = percentText(gain, value - gain);
  return (
    <p>
      {gain > 0 ? "Has ganado " : "Has perdido "}
      <span className="gain">
        <Amount value={Math.abs(gain)} currency={currency} />
      </span>
      {percent && `, ${percent.replace("−", "")} de lo invertido`}.
    </p>
  );
}

function Holdings({ account: a }: { account: InvestmentAccount }) {
  const open = a.cdts.filter((c) => c.status !== "closed");
  const closed = a.cdts.filter((c) => c.status === "closed");
  const held = a.assets.filter((x) => x.units !== "0" || x.gain === 0);
  const sold = a.assets.filter((x) => !held.includes(x));
  return (
    <>
      <ul>
        {open.map((c) => (
          <li key={c.id} className="agenda-row">
            <div>
              <Link href={cdtPath(c.id)}>{c.name}</Link>
              <p className="muted">
                CDT al {c.terms.annual.replace(".", ",")} %. {c.status === "matured" ? "Venció" : "Vence"} el {shortDate(c.terms.maturity)}, {relativeDay(c.terms.maturity, today())}
              </p>
              {c.pending.length > 0 && <p className="muted">Tiene intereses por registrar</p>}
            </div>
            <Amount value={c.value} currency={a.currency} />
          </li>
        ))}
        {held.map((x) => (
          <li key={x.id} className="agenda-row">
            <div>
              <Link href={assetPath(x.id)}>{x.name}</Link>
              <p className="muted">
                {x.units === "0" ? "Sin unidades todavía" : (
                  <>
                    {x.gain < 0 ? "Pierde" : "Gana"} <Amount value={Math.abs(x.gain)} currency={a.currency} />
                    {x.price && `. Precio del ${shortDate(x.price.date)}`}
                  </>
                )}
              </p>
              {x.stale && <p className="muted">La fuente no respondió la última vez</p>}
            </div>
            <Amount value={x.value} currency={a.currency} />
          </li>
        ))}
        <li className="line">
          <span>Efectivo sin invertir</span>
          <Amount value={a.cash} currency={a.currency} />
        </li>
      </ul>
      {a.cash < 0 && <p className="muted">Está en negativo: falta registrar una transferencia hacia esta cuenta, o corregir el efectivo.</p>}
      {closed.length + sold.length > 0 && (
        <details>
          <summary>Terminadas ({closed.length + sold.length})</summary>
          <ul>
            {closed.map((c) => (
              <li key={c.id} className="agenda-row">
                <div>
                  <Link href={cdtPath(c.id)}>{c.name}</Link>
                  <p className="muted">Terminó el {shortDate(c.closing!.date)}</p>
                </div>
                <Amount value={c.earned.net} currency={a.currency} signed />
              </li>
            ))}
            {sold.map((x) => (
              <li key={x.id} className="agenda-row">
                <div>
                  <Link href={assetPath(x.id)}>{x.name}</Link>
                  <p className="muted">Sin unidades</p>
                </div>
                <Amount value={x.gain} currency={a.currency} signed />
              </li>
            ))}
          </ul>
        </details>
      )}
    </>
  );
}

function One({ account: a, onAdd }: { account: InvestmentAccount; onAdd: Add }) {
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "cash" | null>(null);
  const account = accounts.find((x) => x.id === a.id);
  return (
    <>
      <Link className="back" href="/inversiones">
        Inversiones
      </Link>
      <header className="head">
        <h1>{a.name}</h1>
        <div className="steps">
          <Link className="button quiet" href={transactionsPath({ account_id: a.id })}>
            Ver movimientos
          </Link>
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            Editar
          </button>
        </div>
      </header>
      <BigFigure className="grand-total" value={a.value} currency={a.currency} />
      <Gain gain={a.gain} value={a.value} currency={a.currency} />
      <section className="holding" aria-label="Lo que tiene">
        <Holdings account={a} />
        <div className="actions">
          <button type="button" className="button quiet" onClick={() => setSheet("cash")}>
            Corregir el efectivo
          </button>
        </div>
      </section>
      <AddButtons onAdd={onAdd} />
      {account && <AccountSheet account={account} open={sheet === "edit"} onClose={() => setSheet(null)} />}
      <CashSheet account={a} open={sheet === "cash"} onClose={() => setSheet(null)} />
    </>
  );
}
