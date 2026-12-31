import type { Transaction } from "../../../api/types/transactions/Transaction";
import { tr } from "../../../shared/language/tr.ts";
import { dayOf } from "../../../shared/lib/dates.ts";
import { errorText, messageOf } from "../../../shared/lib/errors.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { asTransaction } from "../../transactions/model/entries.ts";
import { describe } from "../../transactions/model/transactions.ts";
import { useChoose, useClashes } from "../facades/clashes.ts";
import { actionName, areaName, canApply, type Clash, ownName, written } from "../model/clashes.ts";

/** What two devices wrote about the same thing: only the person knows which one is right. */
export function Clashes() {
  const all = useClashes();
  if (!all.length) return null;
  return (
    <section aria-labelledby="t-clashes">
      <h3 id="t-clashes">{tr("Cambios que chocaron")}</h3>
      <p className="muted">{tr("Se hicieron sin ver lo del otro dispositivo y no se pudieron aplicar. Lo que elijas queda igual en todos.")}</p>
      {all.map((c) => (
        <One key={`${c.device}/${c.number}`} clash={c} />
      ))}
    </section>
  );
}

function One({ clash: c }: { clash: Clash }) {
  const choose = useChoose(c);
  const mine = written(c);
  const pick = (isMine: boolean) => choose.mutate(isMine, { onSuccess: () => notify(isMine ? tr("Cambio aplicado") : tr("Cambio descartado")) });
  return (
    <article className="change-notice" aria-label={tr("Cambio que chocó")}>
      <div>
        <strong>{ownName(c) ?? areaName(c)}</strong>
        <span className="status muted">
          {areaName(c)}, {actionName(c)}, <Day date={dayOf(c.at / 1000)} />
        </span>
      </div>
      {c.why?.code && <p>{errorText(c.why)}</p>}
      {(mine || c.now) && (
        <div className="versions">
          {mine && <Side name={tr("El cambio")} tx={asTransaction(mine)} />}
          {c.now && <Side name={tr("Como está ahora")} tx={c.now} />}
        </div>
      )}
      {choose.isError && (
        <p className="error" role="alert">
          {messageOf(choose.error)}
        </p>
      )}
      <div className="actions">
        {canApply(c) && (
          <button type="button" className="button" disabled={choose.isPending} onClick={() => pick(true)}>
            {tr("Aplicar el cambio")}
          </button>
        )}
        <button type="button" className="button" disabled={choose.isPending} onClick={() => pick(false)}>
          {tr("Dejarlo como está")}
        </button>
      </div>
    </article>
  );
}

function Side({ name, tx }: { name: string; tx: Transaction }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const v = describe(tx, accounts, categories);
  return (
    <div className="line">
      <span>
        {name}
        <span className="status muted">
          {v.title}, <Day date={tx.date} />, {v.title === v.category ? v.account : `${v.category}, ${v.account}`}
        </span>
      </span>
      <Amount value={v.amount} currency={v.currency} signed={v.signed} />
    </div>
  );
}
