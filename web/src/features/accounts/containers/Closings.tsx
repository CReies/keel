import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useClosing, useReopen } from "../facades/accounts.ts";
import type { Closing } from "../../../api/types/accounts/Closing";
import type { Account } from "../../../api/types/accounts/Account";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function Closings({ closings, account }: { closings: Closing[]; account: Account }) {
  const reopen = useReopen(account.id);
  const close = useClosing(account.id);
  return (
    <details className="closings">
      <summary>{tr("Fechas cuadradas")}</summary>
      <ul>
        {closings.map((c) => (
          <li key={c.date} className="line">
            <span>
              <Day date={c.date} />
              {c.change !== 0 && <span className="status error">{tr("Cambió después")}</span>}
            </span>
            <button
              type="button"
              className="button quiet"
              aria-label={tr("Quitar el cuadre del {date}", { date: shortDate(c.date) })}
              disabled={reopen.isPending}
              // The list disappears when the last one is removed: with `mutate` the notice would be lost.
              onClick={() =>
                void reopen
                  .mutateAsync(c)
                  .then(() => notify(tr("Cuadre quitado"), c.change ? undefined : () => close.mutateAsync(c).then(() => notify(tr("Cuadre recuperado")))))
                  .catch(notifyError)
              }
            >
              {tr("Quitar")}
            </button>
            <Amount value={c.balance} currency={account.currency} />
          </li>
        ))}
      </ul>
    </details>
  );
}
