import { useEffect } from "react";
import { useUndoProposal, useConfirmProposal, useCancelProposal } from "../facades/banker.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { ProposalView } from "../../../api/types/banker/ProposalView";
import { asTransaction } from "../../transactions/model/entries.ts";
import { dayName, shortDate, today } from "../../../shared/lib/dates.ts";
import { notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { KIND_NAME } from "../../transactions/model/transactions.ts";
import { FileList } from "../../../shared/ui/blocks/FileList.tsx";
import { useRecord } from "../../transactions/containers/RecordSheet.tsx";
import { useRecordingBeside } from "../../transactions/containers/useRecording.ts";
import { STATUS_NAME } from "../model/banker.ts";
import { mainCurrency, taxName } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** What the assistant understood. Nothing is saved until the user confirms it. */
export function Proposal({ p }: { p: ProposalView }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const edit = useRecord();
  const undo = useUndoProposal(p.id);
  const confirm = useConfirmProposal(p.id);
  const cancel = useCancelProposal(p.id);
  const d = p.data;
  const open = p.status === "open";
  // Answered here, there is nothing left to review beside.
  const { beside, close } = useRecordingBeside();
  const done = !open && beside?.id === d.id;
  useEffect(() => {
    if (done) close();
  }, [done, close]);
  const account = accounts.find((a) => a.id === d.account_id);
  const target = accounts.find((a) => a.id === d.to_account_id);
  const category = categories.find((c) => c.id === d.category_id);
  const parent = categories.find((c) => c.id === category?.parent_id);
  const refund = d.kind !== "transfer" && d.amount < 0;
  const kind = refund ? tr("Devolución") : d.card?.nature === "payment" ? tr("Pago de tarjeta") : KIND_NAME[d.kind];
  const busy = confirm.isPending || cancel.isPending || undo.isPending;
  const name = d.description || kind;
  return (
    <article className={`proposal ${p.status}`} aria-label={`${kind}: ${name}`}>
      <header>
        <p>{kind}</p>
        <p className="proposal-amount">
          <Amount value={Math.abs(d.amount)} currency={account?.currency ?? mainCurrency()} />
        </p>
      </header>
      <dl>
        {d.description && (
          <div>
            <dt>{tr("Descripción")}</dt>
            <dd>{d.description}</dd>
          </div>
        )}
        <div>
          <dt>{target ? tr("Desde") : tr("Cuenta")}</dt>
          <dd>{account?.name ?? tr("Cuenta archivada")}</dd>
        </div>
        {target && (
          <div>
            <dt>{tr("Hacia")}</dt>
            <dd>
              {target.name}
              {d.to_amount !== null && (
                <>
                  {rich(", llegan {amount}", { amount: <Amount value={d.to_amount} currency={target.currency} /> })}
                </>
              )}
            </dd>
          </div>
        )}
        {d.kind !== "transfer" && (
          <div>
            <dt>{tr("Categoría")}</dt>
            <dd>{category ? `${parent ? `${parent.name}, ` : ""}${category.name}` : tr("Sin categoría")}</dd>
          </div>
        )}
        <div>
          <dt>{tr("Fecha")}</dt>
          <dd>{d.date === today() ? tr("Hoy, {date}", { date: shortDate(d.date) }) : dayName(d.date)}</dd>
        </div>
        {(d.card?.nature === "purchase" || d.card?.nature === "advance") && (
          <div>
            <dt>{tr("Cuotas")}</dt>
            <dd>
              {d.card.installments}
              {d.card.installments > 1 && (d.card.with_interest ? tr(", con interés") : tr(", sin interés"))}
            </dd>
          </div>
        )}
        {d.charges_gmf && (
          <div>
            <dt>{taxName()}</dt>
            <dd>{tr("Se suma")}</dd>
          </div>
        )}
        {d.note && (
          <div>
            <dt>{tr("Nota")}</dt>
            <dd>{d.note}</dd>
          </div>
        )}
        {p.files.length > 0 && (
          <div>
            <dt>{tr("Adjuntos")}</dt>
            <dd>
              <FileList files={p.files} />
            </dd>
          </div>
        )}
      </dl>
      {p.similar.length > 0 && (
        <div className="notice">
          <p>
            {rich("{strong} Mismo monto y misma cuenta:", { strong: <strong>{tr("Puede estar repetido.")}</strong> })}
          </p>
          <ul>
            {p.similar.map((s, i) => (
              <li key={i}>
                {s.description || tr("Sin descripción")}, {shortDate(s.date)}
                {s.waiting && ` ${tr("(propuesto antes, sin confirmar)")}`}
              </li>
            ))}
          </ul>
        </div>
      )}
      {open && p.changes_saved && <p className="proposal-change">{tr("Al confirmar, cambia el que ya guardaste.")}</p>}
      {open ? (
        <footer>
          <button
            type="button"
            className="button strong"
            disabled={busy}
            onClick={() => confirm.mutate(undefined, { onError: notifyError })}
          >
            {confirm.isPending ? tr("Guardando…") : tr("Confirmar")}
          </button>
          <button type="button" className="button" disabled={busy} onClick={() => edit(asTransaction(d, p.files), undefined, true)}>
            {tr("Editar")}
          </button>
          <button type="button" className="button quiet" disabled={busy} onClick={() => cancel.mutate(undefined, { onError: notifyError })}>
            {tr("Cancelar")}
          </button>
        </footer>
      ) : (
        <footer>
          <p role="status">{STATUS_NAME[p.status as keyof typeof STATUS_NAME]}</p>
          {p.status === "confirmed" && (
            <button type="button" className="button quiet" disabled={busy} onClick={() => undo.mutate(undefined, { onError: notifyError })}>
              {p.changes_saved ? tr("Dejarlo como estaba") : tr("Deshacer")}
            </button>
          )}
        </footer>
      )}
    </article>
  );
}
