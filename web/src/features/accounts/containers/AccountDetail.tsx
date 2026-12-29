import { useState } from "react";
import { useAccounts } from "../facades/accounts.ts";
import type { Account } from "../../../api/types/accounts/Account";
import { Loading, Failure, Missing } from "../../../shared/ui/blocks/states.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useSearch } from "../../../shared/lib/route.ts";
import { accountPath } from "../model/accounts.ts";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { AccountSheet } from "./AccountSheet.tsx";
import { Unverified } from "./Unverified.tsx";
import { Reconcile } from "./Reconcile.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function AccountDetail() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useAccounts();
  if (q.isPending) return <Loading title={tr("Cuenta")} />;
  if (q.isError) return <Failure title={tr("Cuenta")} error={q.error} onRetry={() => void q.refetch()} />;
  const account = q.data.find((c) => c.id === id);
  if (!account) return <Missing title={tr("Cuenta")} text={tr("Esa cuenta no existe.")} href="/cuentas" back={tr("Ver cuentas")} />;
  return <Detail key={account.id} account={account} />;
}

function Detail({ account }: { account: Account }) {
  const [editing, setEditing] = useState(false);
  return (
    <>
      <Link className="back" href={account.kind === "card" || account.kind === "loan" ? accountPath(account) : "/cuentas"}>
        {account.kind === "card" ? tr("Tarjeta") : account.kind === "loan" ? tr("Préstamo") : tr("Cuentas")}
      </Link>
      <header className="head">
        <h1>{account.name}</h1>
        <div className="steps">
          <Link className="button quiet" href={transactionsPath({ account_id: account.id })}>
            {tr("Ver movimientos")}
          </Link>
          {account.kind !== "loan" && (
            <button type="button" className="button quiet" onClick={() => setEditing(true)}>
              {tr("Editar")}
            </button>
          )}
        </div>
      </header>
      <BigFigure className="grand-total" value={account.balance} currency={account.currency} />
      <div className="reconciliation">
        <Reconcile account={account} />
        <Unverified account={account} />
      </div>
      <AccountSheet account={account} open={editing} onClose={() => setEditing(false)} />
    </>
  );
}
