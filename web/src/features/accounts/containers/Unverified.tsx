import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useVerify } from "../../transactions/facades/changes.ts";
import { useAccounts } from "../facades/accounts.ts";
import { useTransactions } from "../../transactions/facades/transactions.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { Account } from "../../../api/types/accounts/Account";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { amountIn } from "../model/accounts.ts";
import { describe } from "../../transactions/model/transactions.ts";
import { tr } from "../../../shared/language/tr.ts";

export function Unverified({ account }: { account: Account }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const q = useTransactions({ account_id: account.id, verified: false });
  const mark = useVerify(account.id);
  const list = (q.data?.pages ?? []).flatMap((p) => p.transactions).filter((m) => m.kind !== "opening");
  const verify = (txs: Transaction[]) =>
    mark.mutate(
      { list: txs, verified: true },
      {
        onSuccess: () =>
          notify(txs.length === 1 ? tr("Movimiento verificado") : `${pluralize(txs.length, "movimiento")} verificados`, () =>
            mark.mutateAsync({ list: txs, verified: false }),
          ),
        onError: notifyError,
      },
    );
  return (
    <section aria-labelledby="t-verify">
      <h2 id="t-verify">{tr("Sin verificar")}</h2>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : list.length ? (
        <>
          <p className="muted">{tr("Marca los que ya viste en el banco.")}</p>
          <ul className="verify">
            {list.map((m) => {
              const v = describe(m, accounts, categories);
              return (
                <li key={m.id}>
                  <label className="row">
                    <input type="checkbox" checked={false} disabled={mark.isPending} onChange={() => verify([m])} />
                    <span className="row-text">
                      <span className="row-title">{v.title}</span>
                      <span className="muted"><Day date={m.date} /></span>
                    </span>
                    <Amount value={amountIn(m, account)} currency={account.currency} signed />
                  </label>
                </li>
              );
            })}
          </ul>
          <div className="actions">
            {list.length > 1 && (
              <button type="button" className="button" disabled={mark.isPending} onClick={() => verify(list)}>
                {q.hasNextPage ? tr("Verificar estos {count}", { count: list.length }) : tr("Verificar todos")}
              </button>
            )}
            {q.hasNextPage && (
              <button type="button" className="button quiet" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>
                {tr("Ver más")}
              </button>
            )}
          </div>
        </>
      ) : (
        <p className="muted">{account.transactions ? tr("Todos los movimientos están verificados.") : tr("Esta cuenta aún no tiene movimientos.")}</p>
      )}
    </section>
  );
}
