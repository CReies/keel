import type { ReactNode } from "react";
import type { AssetView } from "../../../api/types/investments/AssetView";
import type { CdtView } from "../../../api/types/investments/CdtView";
import type { Currency } from "../../../api/types/shared/Currency";
import type { InvestmentAccount } from "../../../api/types/investments/InvestmentAccount";
import { relativeDay, today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { assetPath, cdtPath } from "../model/investments.ts";
import { formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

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
          <span>{tr("Efectivo sin invertir")}</span>
          <Amount value={a.cash} currency={a.currency} />
        </li>
      </ul>
      {!a.value && !a.cash && !a.cdts.length && !a.assets.length && <p className="muted">{tr("Todavía no has agregado lo que tienes aquí.")}</p>}
      {a.cash < 0 && <p className="muted">{tr("Está en negativo: falta registrar una transferencia hacia esta cuenta, o corregir el efectivo.")}</p>}
      {closed.length + sold.length > 0 && (
        <details>
          <summary>{tr("Terminadas ({value})", { value: closed.length + sold.length })}</summary>
          <ul>
            {closed.map((c) => (
              <HoldingRow key={c.id} name={c.name} href={cdtPath(c.id)} value={c.earned.net} currency={a.currency} signed>
                <p className="muted">{rich("Terminó el {date}", { date: <Day date={c.closing!.date} /> })}</p>
              </HoldingRow>
            ))}
            {sold.map((x) => (
              <HoldingRow key={x.id} name={x.name} href={assetPath(x.id)} value={x.gain} currency={a.currency} signed>
                <p className="muted">{tr("Sin unidades")}</p>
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
      {tr("CDT al {rate} %.", { rate: formatDecimal(c.terms.annual) })}{" "}
      {rich(c.status === "matured" ? "Venció el {date}, {when}." : "Vence el {date}, {when}.", { date: <Day date={c.terms.maturity} />, when: relativeDay(c.terms.maturity, today()) })}
    </p>
    {c.pending.length > 0 && <p className="muted">{tr("Tiene intereses por registrar")}</p>}
  </HoldingRow>
);

const AssetRow = ({ asset: x }: { asset: AssetView }) => (
  <HoldingRow name={x.name} href={assetPath(x.id)} value={x.value} currency={x.currency}>
    <p className="muted">{x.units === "0" ? tr("Sin unidades todavía") : <Standing asset={x} />}</p>
    {x.stale && <p className="muted">{tr("La fuente no respondió la última vez")}</p>}
  </HoldingRow>
);

const Standing = ({ asset: x }: { asset: AssetView }) => (
  <>
    {x.gain < 0 ? tr("Pierde") : tr("Gana")} <Amount value={Math.abs(x.gain)} currency={x.currency} />
    {x.price && (
      <>
        {rich(". Precio del {date}", { date: <Day date={x.price.date} /> })}
      </>
    )}
  </>
);
