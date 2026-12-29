import { useState } from "react";
import { AccountSheet } from "../../accounts/containers/AccountSheet.tsx";
import type { InvestmentAccount } from "../../../api/types/investments/InvestmentAccount";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { AddButtons, type Add } from "../ui/AddButtons.tsx";
import { Gain } from "../ui/Gain.tsx";
import { Holdings } from "../ui/Holdings.tsx";
import { CashSheet } from "./CashSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** What a single account holds. */
export function InvestmentAccountView({ account: a, onAdd }: { account: InvestmentAccount; onAdd: Add }) {
  const { data: accounts = [] } = useAccounts();
  const [sheet, setSheet] = useState<"edit" | "cash" | null>(null);
  const account = accounts.find((x) => x.id === a.id);
  return (
    <>
      <Link className="back" href="/inversiones">
        {tr("Inversiones")}
      </Link>
      <header className="head">
        <h1>{a.name}</h1>
        <div className="steps">
          <Link className="button quiet" href={transactionsPath({ account_id: a.id })}>
            {tr("Ver movimientos")}
          </Link>
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            {tr("Editar")}
          </button>
        </div>
      </header>
      <BigFigure className="grand-total" value={a.value} currency={a.currency} />
      <Gain gain={a.gain} value={a.value} currency={a.currency} />
      <section className="holding" aria-label={tr("Lo que tiene")}>
        <Holdings account={a} />
        <div className="actions">
          <button type="button" className="button quiet" onClick={() => setSheet("cash")}>
            {tr("Corregir el efectivo")}
          </button>
        </div>
      </section>
      <AddButtons onAdd={onAdd} />
      {account && <AccountSheet account={account} open={sheet === "edit"} onClose={() => setSheet(null)} />}
      <CashSheet account={a} open={sheet === "cash"} onClose={() => setSheet(null)} />
    </>
  );
}
