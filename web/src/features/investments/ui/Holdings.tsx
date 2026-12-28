import type { ReactNode } from "react";
import type { AssetView } from "../../../api/types/AssetView";
import type { CdtView } from "../../../api/types/CdtView";
import type { Currency } from "../../../api/types/Currency";
import type { InvestmentAccount } from "../../../api/types/InvestmentAccount";
import { relativeDay, today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { assetPath, cdtPath } from "../model/investments.ts";
import { formatDecimal } from "../../../shared/lib/decimal.ts";

/** What an account holds, its cash and what already ended. */
export function Holdings({ account: a }: { account: InvestmentAccount }) {
  const open = a.cdts.filter((c) => c.status !== "closed");
  const closed = a.cdts.filter((c) => c.status === "closed");
  const held = a.assets.filter((x) => x.units !== "0" || x.gain === 0);
  const sold = a.assets.filter((x) => !held.includes(x));
  return (
    <>
      <ul>
        {open.map((c) => (
          <CdtRow key={c.id} cdt={c} currency={a.currency} />
        ))}
        {held.map((x) => (
          <AssetRow key={x.id} asset={x} />
        ))}
        <li className="line">
          <span>Efectivo sin invertir</span>
          <Amount value={a.cash} currency={a.currency} />
        </li>
      </ul>
      {!a.value && !a.cash && !a.cdts.length && !a.assets.length && <p className="muted">Todavía no has agregado lo que tienes aquí.</p>}
      {a.cash < 0 && <p className="muted">Está en negativo: falta registrar una transferencia hacia esta cuenta, o corregir el efectivo.</p>}
      {closed.length + sold.length > 0 && (
        <details>
          <summary>Terminadas ({closed.length + sold.length})</summary>
          <ul>
            {closed.map((c) => (
              <HoldingRow key={c.id} name={c.name} href={cdtPath(c.id)} value={c.earned.net} currency={a.currency} signed>
                <p className="muted">Terminó el <Day date={c.closing!.date} /></p>
              </HoldingRow>
            ))}
            {sold.map((x) => (
              <HoldingRow key={x.id} name={x.name} href={assetPath(x.id)} value={x.gain} currency={a.currency} signed>
                <p className="muted">Sin unidades</p>
              </HoldingRow>
            ))}
          </ul>
        </details>
      )}
    </>
  );
}

type RowProps = { name: string; href: string; value: number; currency: Currency; signed?: boolean; children: ReactNode };

const HoldingRow = ({ name, href, value, currency, signed = false, children }: RowProps) => (
  <li className="agenda-row">
    <div>
      <Link href={href}>{name}</Link>
      {children}
    </div>
    <Amount value={value} currency={currency} signed={signed} />
  </li>
);

const CdtRow = ({ cdt: c, currency }: { cdt: CdtView; currency: Currency }) => (
  <HoldingRow name={c.name} href={cdtPath(c.id)} value={c.value} currency={currency}>
    <p className="muted">
      CDT al {formatDecimal(c.terms.annual)} %. {c.status === "matured" ? "Venció" : "Vence"} el <Day date={c.terms.maturity} />, {relativeDay(c.terms.maturity, today())}
    </p>
    {c.pending.length > 0 && <p className="muted">Tiene intereses por registrar</p>}
  </HoldingRow>
);

const AssetRow = ({ asset: x }: { asset: AssetView }) => (
  <HoldingRow name={x.name} href={assetPath(x.id)} value={x.value} currency={x.currency}>
    <p className="muted">{x.units === "0" ? "Sin unidades todavía" : <Standing asset={x} />}</p>
    {x.stale && <p className="muted">La fuente no respondió la última vez</p>}
  </HoldingRow>
);

const Standing = ({ asset: x }: { asset: AssetView }) => (
  <>
    {x.gain < 0 ? "Pierde" : "Gana"} <Amount value={Math.abs(x.gain)} currency={x.currency} />
    {x.price && (
      <>
        . Precio del <Day date={x.price.date} />
      </>
    )}
  </>
);
