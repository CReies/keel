import { useState } from "react";
import type { Loan } from "../../../api/types/loans/Loan";
import type { LoanMovement } from "../../../api/types/loans/LoanMovement";
import { shortDate } from "../../../shared/lib/dates.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useForgetPayment } from "../facades/loans.ts";
import { movementName } from "../model/loans.ts";
import { InterestSheet } from "./InterestSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** One of the payments, charges and adjustments of a loan. */
export function MovementRow({ loan: l, movement: m }: { loan: Loan; movement: LoanMovement }) {
  const { data: accounts = [] } = useAccounts();
  const [open, setOpen] = useState(false);
  const forget = useForgetPayment(l.id, m.transaction_id);
  const account = accounts.find((a) => a.id === m.account_id)?.name;
  return (
    <li className="agenda-row">
      <div>
        <span>{movementName(m)}</span>
        <p className="muted">
          <Day date={m.date} />
          {account && `, ${account}`}
          {m.interest > 0 && (
            <>
              {rich(". Intereses: {amount}", { amount: <Amount value={m.interest} currency={l.currency} /> })}
            </>
          )}
        </p>
      </div>
      <Amount value={m.amount} currency={l.currency} signed={m.kind === "adjustment"} />
      {m.kind === "payment" && !l.archived && (
        <div className="row-actions">
          <button type="button" className="button quiet" aria-label={tr("Intereses del abono del {date}", { date: shortDate(m.date) })} onClick={() => setOpen(true)}>
            {tr("Intereses")}
          </button>
          <button
            type="button"
            className="button quiet"
            disabled={forget.isPending}
            aria-label={tr("Quitar el abono del {date}", { date: shortDate(m.date) })}
            onClick={() => void forget.mutateAsync(undefined).then(() => notify(tr("Abono quitado")), notifyError)}
          >
            {tr("Quitar")}
          </button>
          <InterestSheet loan={l} movement={m} open={open} onClose={() => setOpen(false)} />
        </div>
      )}
    </li>
  );
}
