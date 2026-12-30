import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useState } from "react";
import { useAccounts } from "../facades/accounts.ts";
import type { Account } from "../../../api/types/accounts/Account";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { accountPath, groupAccounts, type AccountGroup, type AccountSection } from "../model/accounts.ts";
import { AccountSheet } from "./AccountSheet.tsx";
import { ImportLink } from "../../../shared/ui/elements/ImportLink.tsx";
import { isLocal } from "../../../shared/lib/edition.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function Accounts() {
  const q = useAccounts();
  const [creating, setCreating] = useState(false);
  if (q.isPending) return <Loading title={tr("Cuentas")} />;
  if (q.isError) return <Failure title={tr("Cuentas")} error={q.error} onRetry={() => void q.refetch()} />;
  const active = q.data.filter((c) => !c.archived);
  const archived = q.data.filter((c) => c.archived);
  return (
    <>
      <header className="head">
        <h1>{tr("Cuentas")}</h1>
        <button type="button" className={active.length ? "button" : "button strong"} onClick={() => setCreating(true)}>
          {tr("Agregar cuenta")}
        </button>
      </header>
      {active.length ? (
        groupAccounts(active).map((g) => <List key={g.title} group={g} />)
      ) : (
        <div className="empty">
          <p>{isLocal ? tr("Agrega tus bancos, billeteras y efectivo con el saldo que tienen hoy, o importa un archivo CSV o de Actual.") : tr("Agrega tus bancos, billeteras y efectivo con el saldo que tienen hoy, o importa tus extractos.")}</p>
          <ImportLink />
        </div>
      )}
      {active.length > 0 && (
        <div className="actions">
          {!active.some((c) => c.kind === "investment") && (
            <Link className="button wrap" href="/inversiones">
              {tr("Agregar un CDT, un fondo o acciones")}
            </Link>
          )}
          {!active.some((c) => c.kind === "loan") && (
            <Link className="button wrap" href="/prestamos">
              {tr("Agregar un préstamo")}
            </Link>
          )}
        </div>
      )}
      {archived.length > 0 && (
        <details className="archived">
          <summary>{tr("Archivadas ({length})", { length: archived.length })}</summary>
          <AccountLines accounts={archived} />
        </details>
      )}
      <AccountSheet open={creating} onClose={() => setCreating(false)} />
    </>
  );
}

const MORE: Partial<Record<AccountSection, [path: string, text: string]>> = {
  cards: ["/tarjetas", tr("Ver cupos")],
  investments: ["/inversiones", tr("Ver inversiones")],
  lent: ["/prestamos", tr("Ver préstamos")],
  borrowed: ["/prestamos", tr("Ver préstamos")],
};

function List({ group }: { group: AccountGroup }) {
  const more = MORE[group.section];
  return (
    <section className="sum">
      {more ? (
        <header className="head">
          <h2>{group.title}</h2>
          <Link className="button quiet" href={more[0]}>
            {more[1]}
          </Link>
        </header>
      ) : (
        <h2>{group.title}</h2>
      )}
      <AccountLines accounts={group.accounts} />
      {group.accounts.length > 1 && (
        <p className="line total">
          <span>{tr("Total")}</span>
          <Amount value={group.total} currency={group.currency} />
        </p>
      )}
    </section>
  );
}

const AccountLines = ({ accounts }: { accounts: Account[] }) => (
  <ul>
    {accounts.map((c) => (
      <li key={c.id}>
        <Link className="line" href={accountPath(c)}>
          <span>
            {c.name}
            <AccountStatus account={c} />
          </span>
          <Amount value={c.value} currency={c.currency} />
        </Link>
      </li>
    ))}
  </ul>
);

export function AccountStatus({ account: c }: { account: Account }) {
  if (c.kind === "investment" || c.kind === "loan") return null;
  if (!c.closed_until) return <span className="status muted">{tr("Sin cuadrar")}</span>;
  if (!c.closed_change) return <span className="status muted">{rich("Cuadrada al {date}", { date: <Day date={c.closed_until} /> })}</span>;
  return <span className="status error">{rich("Cambió después de cuadrarla al {date}", { date: <Day date={c.closed_until} /> })}</span>;
}
