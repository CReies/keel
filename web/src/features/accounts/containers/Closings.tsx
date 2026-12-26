import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useClosing, useReopen } from "../facades/accounts.ts";
import type { Closing } from "../../../api/types/Closing";
import type { Account } from "../../../api/types/Account";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";

export function Closings({ closings, account }: { closings: Closing[]; account: Account }) {
  const reopen = useReopen(account.id);
  const close = useClosing(account.id);
  return (
    <details className="closings">
      <summary>Fechas cuadradas</summary>
      <ul>
        {closings.map((c) => (
          <li key={c.date} className="line">
            <span>
              <Day date={c.date} />
              {c.change !== 0 && <span className="status error">Cambió después</span>}
            </span>
            <button
              type="button"
              className="button quiet"
              aria-label={`Quitar el cuadre del ${shortDate(c.date)}`}
              disabled={reopen.isPending}
              // The list disappears when the last one is removed: with `mutate` the notice would be lost.
              onClick={() =>
                void reopen
                  .mutateAsync(c)
                  .then(() => notify("Cuadre quitado", c.change ? undefined : () => close.mutateAsync(c).then(() => notify("Cuadre recuperado"))))
                  .catch(notifyError)
              }
            >
              Quitar
            </button>
            <Amount value={c.balance} currency={account.currency} />
          </li>
        ))}
      </ul>
    </details>
  );
}
