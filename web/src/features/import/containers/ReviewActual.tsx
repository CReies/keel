import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useActual } from "../facades/review.ts";
import { useState } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import type { ActualAccount } from "../../../api/types/import/ActualAccount";
import type { AccountTarget } from "../../../api/types/import/AccountTarget";
import type { ProductStatements } from "../../../api/types/import/ProductStatements";
import type { AccountKind } from "../../../api/types/accounts/AccountKind";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { shortDate } from "../../../shared/lib/dates.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { ACCOUNT_KINDS } from "../../accounts/model/accounts.ts";
import { Comparisons, List, ImportFooter, ImportResult, RowLine } from "../ui/Review.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

type Props = { file: File; statements: ProductStatements[]; hasNext: boolean; onDone: () => void };

export function ReviewActual({ file, statements, hasNext, onDone }: Props) {
  const [accounts, setAccounts] = useState<AccountTarget[]>([]);
  const { q, importMutation } = useActual(file, statements, accounts);
  const done = importMutation.data;

  if (done) {
    return (
      <ImportResult
        created={done.created}
        hasNext={hasNext}
        onDone={onDone}
        accounts={done.accounts.flatMap((x) =>
          x.target.target.action === "use" ? [{ account_id: x.target.target.account_id, name: x.name, comparisons: x.comparisons }] : [],
        )}
      />
    );
  }
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => (accounts.length ? setAccounts([]) : void q.refetch())} />;
  const d = q.data;
  const update = (updated: AccountTarget) => setAccounts(d.accounts.map((x) => (x.target.key === updated.key ? updated : x.target)));
  return (
    <div className="review" aria-busy={q.isFetching}>
      <h2>{tr("Historial de Actual")}</h2>
      <p className="muted">
        {statements.length
          ? tr("Los extractos mandan: cada cuenta entra hasta la fecha del último.")
          : tr("Si agregas también los extractos, cada cuenta se compara con ellos y entra hasta la fecha del último.")}
        {d.already_imported > 0 && ` ${tr("Ya estaban y no se repiten: {count}.", { count: pluralize(d.already_imported, "movimiento") })}`}
      </p>
      <ul>
        {d.accounts.map((x) => (
          <li key={x.target.key}>
            <ActualAccountReview x={x} onChange={update} />
          </li>
        ))}
      </ul>
      {(d.new_categories.length > 0 || d.zero_amounts > 0) && (
        <ul className="muted import-notices">
          {d.new_categories.length > 0 && (
            <li>
              {d.new_categories.length === 1 ? tr("Se crea la categoría") : tr("Se crean las categorías")} {d.new_categories.join(", ")}.
            </li>
          )}
          {d.zero_amounts > 0 && (
            <li>{d.zero_amounts === 1 ? tr("Un movimiento en cero no se importa.") : tr("{zero_amounts} movimientos en cero no se importan.", { zero_amounts: d.zero_amounts })}</li>
          )}
        </ul>
      )}
      <ImportFooter
        included={d.created}
        busy={importMutation.isPending || q.isPlaceholderData}
        blockedBy={d.accounts.every((x) => x.target.target.action === "skip") ? tr("Elige al menos una cuenta.") : undefined}
        error={importMutation.isError ? messageOf(importMutation.error) : undefined}
        onImport={() => importMutation.mutate()}
      />
    </div>
  );
}

function ActualAccountReview({ x, onChange }: { x: ActualAccount; onChange: (d: AccountTarget) => void }) {
  const { data: accounts = [] } = useAccounts();
  const { target } = x.target;
  const skipped = target.action === "skip";
  const value = target.action === "use" ? target.account_id : target.action;
  function choose(v: string) {
    onChange({
      ...x.target,
      target:
        v === "skip" ? { action: "skip" } : v === "create" ? { action: "create", name: x.name, kind: "bank" } : { action: "use", account_id: v },
    });
  }
  return (
    <section className="imported-account" aria-label={x.name}>
      <header className="line">
        <h3>{x.name}</h3>
        {!skipped && <Amount value={x.keel_balance} currency={mainCurrency()} />}
      </header>
      <div className="target">
        <Field label={tr("Destino")}>
          {(a) => (
            <select {...a} value={value} onChange={(e) => choose(e.target.value)}>
              <option value="create">{tr("Cuenta nueva")}</option>
              {accounts.filter((c) => c.kind !== "loan").map((c) => (
                <option key={c.id} value={c.id}>
                  {tr("Unir con {name}", { name: c.name })}
                </option>
              ))}
              <option value="skip">{tr("No importar")}</option>
            </select>
          )}
        </Field>
        {target.action === "create" && (
          <Field label={tr("Tipo")}>
            {(a) => (
              <select {...a} value={target.kind} onChange={(e) => onChange({ ...x.target, target: { ...target, kind: e.target.value as AccountKind } })}>
                {ACCOUNT_KINDS.map(([k, n]) => (
                  <option key={k} value={k}>
                    {n}
                  </option>
                ))}
              </select>
            )}
          </Field>
        )}
        {!skipped && !x.has_statements && (
          <Field label={tr("Hasta")}>
            {(a) => <input {...a} type="date" value={x.target.to ?? ""} onChange={(e) => e.target.value && onChange({ ...x.target, to: e.target.value })} />}
          </Field>
        )}
      </div>
      <p className="muted">
        {skipped ? tr("No entra.") : entersText(x)}
        {x.after > 0 && !skipped && ` ${tr("Posteriores que quedan por fuera: {count}.", { count: x.after })}`}
        {!skipped && !x.has_statements && ` ${tr("Sin extracto para comparar.")}`}
      </p>
      {!skipped && (
        <>
          <Comparisons list={x.comparisons} currency={mainCurrency()} />
          {x.gaps.map(([a, b]) => (
            <p key={a} className="muted">
              {rich("Falta un extracto entre el {date} y el {date2}.", { date: <Day date={a} />, date2: <Day date={b} /> })}
            </p>
          ))}
          <List title={tr("Solo en el extracto, entran ({length})", { length: x.statement_only.length })} items={x.statement_only}>
            {(f) => <li key={f.date + f.description + f.amount} className="row"><RowLine row={f} currency={mainCurrency()} /></li>}
          </List>
          <List title={tr("Solo en Actual, quedan por fuera ({length})", { length: x.actual_only.length })} items={x.actual_only}>
            {(f) => <li key={f.date + f.description + f.amount} className="row"><RowLine row={f} currency={mainCurrency()} /></li>}
          </List>
          <List title={tr("El extracto no los detalla, pero su saldo los confirma ({length})", { length: x.confirmed_by_balance.length })} items={x.confirmed_by_balance}>
            {(f) => <li key={f.date + f.description + f.amount} className="row"><RowLine row={f} currency={mainCurrency()} /></li>}
          </List>
        </>
      )}
    </section>
  );
}

function entersText({ included, target }: ActualAccount) {
  const count = pluralize(included, "movimiento");
  return target.to ? tr("Entran {count} hasta el {date}.", { count, date: shortDate(target.to) }) : tr("Entran {count}.", { count });
}
