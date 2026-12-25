import { useState } from "react";
import { messageOf, errorText } from "../shared/lib/errors.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Transaction } from "../api/types/Transaction";
import { dayOf, shortDate, timeOf } from "../shared/lib/dates.ts";
import { pluralize } from "../shared/lib/money.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { usePath } from "../shared/lib/route.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { describe } from "../transactions/model.ts";
import { useRecord } from "../transactions/RecordSheet.tsx";
import { useConnection } from "../infrastructure/offline/connection.ts";
import type { Queued } from "../infrastructure/storage/db.ts";
import { asTransaction } from "./entries.ts";
import { discard, isSendable, keepMine, keepTheirs, useOutbox } from "../infrastructure/offline/outbox.ts";
import { update, useInstalled } from "../infrastructure/worker.ts";

const useVisible = () => useOutbox().filter((q) => !q.discarded);

/** On every screen: that what is seen may be old, and what is still to be sent. */
export function ConnectionNotice() {
  const { online, seenAt } = useConnection();
  const queued = useVisible();
  const path = usePath();
  const installed = useInstalled();
  const stuck = queued.filter((q) => !isSendable(q)).length;
  const seen = Math.floor(seenAt / 1000);
  const toSend = online ? stuck : queued.length;
  const count = stuck
    ? `${pluralize(stuck, "movimiento")} por revisar`
    : `${pluralize(queued.length, "movimiento")} por enviar`;
  return (
    <div role="status" className={online && !toSend && installed !== "outdated" ? "sr-only" : "connection"}>
      {!online && (
        <p>
          <strong>Sin conexión con Keel.</strong> {seenAt > 0 && `Ves los datos de las ${timeOf(seen)} del ${shortDate(dayOf(seen))}. `}
          Lo que registres se envía cuando vuelva.
        </p>
      )}
      {toSend > 0 && (path === "/movimientos" ? <p>{count}</p> : <Link href="/movimientos">{count}</Link>)}
      {online && installed === "outdated" && (
        <p>
          Hay una versión nueva de Keel.{" "}
          <button type="button" className="button" onClick={update}>
            Actualizar
          </button>
        </p>
      )}
    </div>
  );
}

/** What was recorded here and Keel does not have. `listed` are the ones already on screen. */
export function Waiting({ listed }: { listed: ReadonlySet<string> }) {
  const queued = useVisible().filter((q) => q.theirs || !listed.has(q.id));
  if (!queued.length) return null;
  return (
    <section className="waiting" aria-labelledby="t-waiting">
      <h2 id="t-waiting">Por enviar</h2>
      <ul>
        {queued.toReversed().map((q) => (
          <li key={q.id}>{q.theirs ? <Conflict queued={q} theirs={q.theirs} /> : <Row queued={q} />}</li>
        ))}
      </ul>
    </section>
  );
}

function useDescribe() {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  return (m: Transaction) => describe(m, accounts, categories);
}

function Row({ queued: q }: { queued: Queued }) {
  const record = useRecord();
  const m = asTransaction(q.input);
  const v = useDescribe()(m);
  return (
    <>
      <button type="button" className="row" onClick={() => record(m)}>
        <span className="row-text">
          <span className="row-title">{v.title}</span>
          <span className="muted">
            {shortDate(m.date)}, {v.title === v.category ? v.account : `${v.category}, ${v.account}`}
          </span>
        </span>
        <Amount value={v.amount} currency={v.currency} signed={v.signed} />
      </button>
      {q.error && (
        <div className="hint">
          <p className="error">Keel no lo aceptó. {errorText(q.error)}</p>
          <div className="actions">
            <button type="button" className="button" onClick={() => record(m)}>
              Corregir
            </button>
            <button type="button" className="button danger" onClick={() => void discard(q.id).then(() => notify("Movimiento descartado"), notifyError)}>
              Descartar
            </button>
          </div>
        </div>
      )}
    </>
  );
}

function Conflict({ queued: q, theirs }: { queued: Queued; theirs: Transaction }) {
  const describeIt = useDescribe();
  const choose = useWrite((mine: boolean) => (mine ? keepMine(q) : keepTheirs(q)));
  const [error, setError] = useState<unknown>();
  const pick = (mine: boolean) =>
    choose.mutate(mine, { onSuccess: () => notify(mine ? "Quedó el de este dispositivo" : "Quedó el de Keel"), onError: setError });
  const side = (name: string, m: Transaction) => {
    const v = describeIt(m);
    return (
      <div className="line">
        <span>
          {name}
          <span className="status muted">
            {v.title}, {shortDate(m.date)}, {v.title === v.category ? v.account : `${v.category}, ${v.account}`}
          </span>
        </span>
        <Amount value={v.amount} currency={v.currency} signed={v.signed} />
      </div>
    );
  };
  return (
    <div className="change-notice" role="group" aria-label="Dos versiones del mismo movimiento">
      <p>Este movimiento se cambió aquí y también desde otro dispositivo. ¿Cuál queda?</p>
      <div className="versions">
        {side("Este dispositivo", asTransaction(q.input))}
        {side("Keel", theirs)}
      </div>
      {error !== undefined && (
        <p className="error" role="alert">
          {messageOf(error)}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button" disabled={choose.isPending} onClick={() => pick(true)}>
          Dejar el de este dispositivo
        </button>
        <button type="button" className="button" disabled={choose.isPending} onClick={() => pick(false)}>
          Dejar el de Keel
        </button>
      </div>
    </div>
  );
}

/** In the settings: whether it opens without a connection. */
export function OfflineStatus() {
  const installed = useInstalled();
  return (
    <p className="muted">
      {installed === "unavailable"
        ? isSecureContext
          ? "Este navegador no puede abrir Keel sin conexión."
          : "Para instalar Keel y abrirlo sin conexión hace falta entrar por HTTPS. Si se cae la red con Keel abierto, puedes seguir registrando."
        : installed === "preparing"
          ? "Preparando Keel para abrir sin conexión…"
          : "Listo para abrir sin conexión. Puedes instalarlo desde el menú del navegador."}
    </p>
  );
}
