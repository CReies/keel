import { useEffect } from "react";
import { useUndoProposal, useConfirmProposal, useCancelProposal } from "../facades/banker.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { ProposalView } from "../../../api/types/ProposalView";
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
  const kind = refund ? "Devolución" : d.card?.nature === "payment" ? "Pago de tarjeta" : KIND_NAME[d.kind];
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
            <dt>Descripción</dt>
            <dd>{d.description}</dd>
          </div>
        )}
        <div>
          <dt>{target ? "Desde" : "Cuenta"}</dt>
          <dd>{account?.name ?? "Cuenta archivada"}</dd>
        </div>
        {target && (
          <div>
            <dt>Hacia</dt>
            <dd>
              {target.name}
              {d.to_amount !== null && (
                <>
                  , llegan <Amount value={d.to_amount} currency={target.currency} />
                </>
              )}
            </dd>
          </div>
        )}
        {d.kind !== "transfer" && (
          <div>
            <dt>Categoría</dt>
            <dd>{category ? `${parent ? `${parent.name}, ` : ""}${category.name}` : "Sin categoría"}</dd>
          </div>
        )}
        <div>
          <dt>Fecha</dt>
          <dd>{d.date === today() ? `Hoy, ${shortDate(d.date)}` : dayName(d.date)}</dd>
        </div>
        {(d.card?.nature === "purchase" || d.card?.nature === "advance") && (
          <div>
            <dt>Cuotas</dt>
            <dd>
              {d.card.installments}
              {d.card.installments > 1 && (d.card.with_interest ? ", con interés" : ", sin interés")}
            </dd>
          </div>
        )}
        {d.charges_gmf && (
          <div>
            <dt>{taxName()}</dt>
            <dd>Se suma</dd>
          </div>
        )}
        {d.note && (
          <div>
            <dt>Nota</dt>
            <dd>{d.note}</dd>
          </div>
        )}
        {p.files.length > 0 && (
          <div>
            <dt>Adjuntos</dt>
            <dd>
              <FileList files={p.files} />
            </dd>
          </div>
        )}
      </dl>
      {p.similar.length > 0 && (
        <div className="notice">
          <p>
            <strong>Puede estar repetido.</strong> Mismo monto y misma cuenta:
          </p>
          <ul>
            {p.similar.map((s, i) => (
              <li key={i}>
                {s.description || "Sin descripción"}, {shortDate(s.date)}
                {s.waiting && " (propuesto antes, sin confirmar)"}
              </li>
            ))}
          </ul>
        </div>
      )}
      {open && p.changes_saved && <p className="proposal-change">Al confirmar, cambia el que ya guardaste.</p>}
      {open ? (
        <footer>
          <button
            type="button"
            className="button strong"
            disabled={busy}
            onClick={() => confirm.mutate(undefined, { onError: notifyError })}
          >
            {confirm.isPending ? "Guardando…" : "Confirmar"}
          </button>
          <button type="button" className="button" disabled={busy} onClick={() => edit(asTransaction(d, p.files), undefined, true)}>
            Editar
          </button>
          <button type="button" className="button quiet" disabled={busy} onClick={() => cancel.mutate(undefined, { onError: notifyError })}>
            Cancelar
          </button>
        </footer>
      ) : (
        <footer>
          <p role="status">{STATUS_NAME[p.status as keyof typeof STATUS_NAME]}</p>
          {p.status === "confirmed" && (
            <button type="button" className="button quiet" disabled={busy} onClick={() => undo.mutate(undefined, { onError: notifyError })}>
              {p.changes_saved ? "Dejarlo como estaba" : "Deshacer"}
            </button>
          )}
        </footer>
      )}
    </article>
  );
}
