import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import type { ActualAccount } from "../api/types/ActualAccount";
import type { AccountTarget } from "../api/types/AccountTarget";
import type { ProductStatements } from "../api/types/ProductStatements";
import type { ActualImport } from "../api/types/ActualImport";
import type { AccountKind } from "../api/types/AccountKind";
import { pluralize } from "../shared/lib/money.ts";
import { shortDate } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { Loading, Failure } from "../shared/ui/blocks/states.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { ACCOUNT_KINDS } from "../features/accounts/model/accounts.ts";
import { Comparisons, List, ImportFooter, ImportResult, RowLine } from "./ui.tsx";

type Props = { file: File; statements: ProductStatements[]; hasNext: boolean; onDone: () => void };

export function ReviewActual({ file, statements, hasNext, onDone }: Props) {
  const [key] = useState(newId);
  const [accounts, setAccounts] = useState<AccountTarget[]>([]);
  const c = useQueryClient();
  const send = (path: string) => {
    const f = new FormData();
    f.set("file", file);
    f.set("options", JSON.stringify({ statements: statements.flatMap((p) => p.statements), accounts }));
    return request<ActualImport>("POST", `/imports/actual${path}`, f);
  };
  const q = useQuery({
    queryKey: ["preview", key, accounts],
    queryFn: () => send("/preview"),
    placeholderData: keepPreviousData,
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
  });
  const importMutation = useMutation({ mutationFn: () => send(""), onSuccess: () => c.invalidateQueries({ predicate: (x) => x.queryKey[0] !== "preview" }) });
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
      <h2>Historial de Actual</h2>
      <p className="muted">
        {statements.length
          ? "Los extractos mandan: cada cuenta entra hasta la fecha del último."
          : "Si agregas también los extractos, cada cuenta se compara con ellos y entra hasta la fecha del último."}
        {d.already_imported > 0 && ` ${pluralize(d.already_imported, "movimiento")} ya ${d.already_imported === 1 ? "estaba" : "estaban"} y no ${d.already_imported === 1 ? "se repite" : "se repiten"}.`}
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
              {d.new_categories.length === 1 ? "Se crea la categoría" : "Se crean las categorías"} {d.new_categories.join(", ")}.
            </li>
          )}
          {d.zero_amounts > 0 && (
            <li>{d.zero_amounts === 1 ? "Un movimiento en cero no se importa." : `${d.zero_amounts} movimientos en cero no se importan.`}</li>
          )}
        </ul>
      )}
      <ImportFooter
        included={d.created}
        busy={importMutation.isPending || q.isPlaceholderData}
        blockedBy={d.accounts.every((x) => x.target.target.action === "skip") ? "Elige al menos una cuenta." : undefined}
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
        {!skipped && <Amount value={x.keel_balance} />}
      </header>
      <div className="target">
        <Field label="Destino">
          {(a) => (
            <select {...a} value={value} onChange={(e) => choose(e.target.value)}>
              <option value="create">Cuenta nueva</option>
              {accounts.filter((c) => c.kind !== "loan").map((c) => (
                <option key={c.id} value={c.id}>
                  Unir con {c.name}
                </option>
              ))}
              <option value="skip">No importar</option>
            </select>
          )}
        </Field>
        {target.action === "create" && (
          <Field label="Tipo">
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
          <Field label="Hasta">
            {(a) => <input {...a} type="date" value={x.target.to ?? ""} onChange={(e) => e.target.value && onChange({ ...x.target, to: e.target.value })} />}
          </Field>
        )}
      </div>
      <p className="muted">
        {skipped ? "No entra." : `${x.included === 1 ? "Entra" : "Entran"} ${pluralize(x.included, "movimiento")}${x.target.to ? ` hasta el ${shortDate(x.target.to)}` : ""}.`}
        {x.after > 0 && !skipped && ` ${x.after === 1 ? "Queda 1 posterior" : `Quedan ${x.after} posteriores`} por fuera.`}
        {!skipped && !x.has_statements && " Sin extracto para comparar."}
      </p>
      {!skipped && (
        <>
          <Comparisons list={x.comparisons} />
          {x.gaps.map(([a, b]) => (
            <p key={a} className="muted">
              Falta un extracto entre el {shortDate(a)} y el {shortDate(b)}.
            </p>
          ))}
          <List title={`Solo en el extracto, entran (${x.statement_only.length})`} items={x.statement_only}>
            {(f) => <li key={f.date + f.description + f.amount} className="row"><RowLine row={f} /></li>}
          </List>
          <List title={`Solo en Actual, quedan por fuera (${x.actual_only.length})`} items={x.actual_only}>
            {(f) => <li key={f.date + f.description + f.amount} className="row"><RowLine row={f} /></li>}
          </List>
          <List title={`El extracto no los detalla, pero su saldo los confirma (${x.confirmed_by_balance.length})`} items={x.confirmed_by_balance}>
            {(f) => <li key={f.date + f.description + f.amount} className="row"><RowLine row={f} /></li>}
          </List>
        </>
      )}
    </section>
  );
}
