import { useState, type ReactNode } from "react";
import type { Comparison } from "../../../api/types/import/Comparison";
import type { Row } from "../../../api/types/import/Row";
import type { AccountKind } from "../../../api/types/accounts/AccountKind";
import type { Currency } from "../../../api/types/shared/Currency";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { accountPath } from "../../accounts/model/accounts.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

const INITIAL_ROWS = 50;

/** Collapsed list. Shows the first ones and lets the rest be requested. */
export function List<T>({ title, items, open = false, children }: { title: string; items: T[]; open?: boolean; children: (t: T) => ReactNode }) {
  const [showAll, setShowAll] = useState(false);
  if (!items.length) return null;
  return (
    <details open={open}>
      <summary>{title}</summary>
      <ul className="read-rows">{(showAll ? items : items.slice(0, INITIAL_ROWS)).map(children)}</ul>
      {!showAll && items.length > INITIAL_ROWS && (
        <button type="button" className="button quiet" onClick={() => setShowAll(true)}>
          {tr("Ver {count}", { count: pluralize(items.length, "movimiento") })}
        </button>
      )}
    </details>
  );
}

export function RowLine({ row, currency = "COP", children }: { row: Row; currency?: Currency | undefined; children?: ReactNode }) {
  return (
    <>
      <span className="row-text">
        <span className="row-title" title={row.description}>
          {row.description || tr("Sin descripción")}
        </span>
        <span className="muted">
          {shortDate(row.date)}
          {children}
        </span>
      </span>
      <Amount value={row.amount} currency={currency} signed />
    </>
  );
}

/** The balances of a bank or a platform against Keel's, one per statement. */
export function Comparisons({ list, currency = "COP", who = tr("el banco") }: { list: Comparison[]; currency?: Currency | undefined; who?: string }) {
  if (!list.length) return null;
  const mismatched = list.filter((c) => c.bank !== c.keel);
  const n = list.length;
  if (!mismatched.length) {
    return (
      <p className="matches">
        {n === 1 ? tr("El saldo al {date} coincide con {who}.", { date: shortDate(list[0]!.to), who }) : tr("Los {n} saldos coinciden con {who}.", { n, who })}
      </p>
    );
  }
  return (
    <div className="mismatches">
      <p className="error">
        {n === 1 ? tr("El saldo no coincide con {who}.", { who }) : tr("Saldos que no coinciden con {who}: {count} de {total}.", { who, count: mismatched.length, total: n })}
      </p>
      <ul>
        {mismatched.slice(0, 12).map((c) => (
          <li key={c.to}>
            {rich("{date}: {who} dice {amount} y Keel, {amount2}.", { date: shortDate(c.to), who, amount: <Amount value={c.bank} currency={currency} />, amount2: <Amount value={c.keel} currency={currency} /> })}
          </li>
        ))}
      </ul>
    </div>
  );
}

export interface ImportedAccount {
  account_id: string;
  name: string;
  kind?: AccountKind | undefined;
  currency?: Currency | undefined;
  comparisons: Comparison[];
  who?: string;
  /** What else did not match. */
  note?: ReactNode;
}

export function ImportResult({ created, accounts, hasNext, onDone }: { created: number; accounts: ImportedAccount[]; hasNext: boolean; onDone: () => void }) {
  return (
    <section className="result">
      <div role="status">
        <h2>{created ? tr("Entraron {count}", { count: pluralize(created, "movimiento") }) : tr("No había movimientos nuevos")}</h2>
      </div>
      <ul>
        {accounts.map((c) => (
          <li key={c.account_id} className="imported-account">
            <Link href={accountPath({ id: c.account_id, kind: c.kind })}>{c.name}</Link>
            <Comparisons list={c.comparisons} currency={c.currency} {...(c.who && { who: c.who })} />
            {c.note}
          </li>
        ))}
      </ul>
      <div className="actions">
        <button type="button" className="button strong" onClick={onDone}>
          {hasNext ? tr("Seguir con el próximo archivo") : tr("Terminar")}
        </button>
      </div>
    </section>
  );
}

export function ImportFooter({ included, busy, blockedBy, error, onImport }: { included: number; busy: boolean; blockedBy?: string | undefined; error?: string | undefined; onImport: () => void }) {
  return (
    <footer className="import-foot">
      {(error ?? blockedBy) && (
        <p className={error ? "error" : "muted"} role={error ? "alert" : undefined}>
          {error ?? blockedBy}
        </p>
      )}
      <button type="button" className="button strong" disabled={busy || Boolean(blockedBy)} onClick={onImport}>
        {busy ? tr("Importando…") : included ? tr("Importar {count}", { count: pluralize(included, "movimiento") }) : tr("Confirmar")}
      </button>
    </footer>
  );
}
