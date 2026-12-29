import { Day } from "../../../shared/ui/elements/Day.tsx";
import { discard, isSendable, useConnection, useOutbox, update, useInstalled, useResolveConflict } from "../facades/pending.ts";
import { useState } from "react";
import { messageOf, errorText } from "../../../shared/lib/errors.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { dayOf, shortDate, timeOf } from "../../../shared/lib/dates.ts";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { usePath } from "../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { describe } from "../model/transactions.ts";
import { useRecord } from "./RecordSheet.tsx";
import type { Queued } from "../../../shared/lib/pending.ts";
import { asTransaction } from "../model/entries.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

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
    ? tr("{count} por revisar", { count: pluralize(stuck, "movimiento") })
    : tr("{count} por enviar", { count: pluralize(queued.length, "movimiento") });
  return (
    <div role="status" className={online && !toSend && installed !== "outdated" ? "sr-only" : "connection"}>
      {!online && (
        <p>
          <strong>{tr("Sin conexión con Keel.")}</strong> {seenAt > 0 && `${tr("Ves los datos de las {time} del {date}.", { time: timeOf(seen), date: shortDate(dayOf(seen)) })} `}
          {tr("Lo que registres se envía cuando vuelva.")}
        </p>
      )}
      {toSend > 0 && (path === "/movimientos" ? <p>{count}</p> : <Link href="/movimientos">{count}</Link>)}
      {online && installed === "outdated" && (
        <p>
          {rich("Hay una versión nueva de Keel. {button}", { button: <button type="button" className="button" onClick={update}>
            {tr("Actualizar")}
          </button> })}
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
      <h2 id="t-waiting">{tr("Por enviar")}</h2>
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
            <Day date={m.date} />, {v.title === v.category ? v.account : `${v.category}, ${v.account}`}
          </span>
        </span>
        <Amount value={v.amount} currency={v.currency} signed={v.signed} />
      </button>
      {q.error && (
        <div className="hint">
          <p className="error">{tr("Keel no lo aceptó. {errorText}", { errorText: errorText(q.error) })}</p>
          <div className="actions">
            <button type="button" className="button" onClick={() => record(m)}>
              {tr("Corregir")}
            </button>
            <button type="button" className="button danger" onClick={() => void discard(q.id).then(() => notify(tr("Movimiento descartado")), notifyError)}>
              {tr("Descartar")}
            </button>
          </div>
        </div>
      )}
    </>
  );
}

function Conflict({ queued: q, theirs }: { queued: Queued; theirs: Transaction }) {
  const describeIt = useDescribe();
  const choose = useResolveConflict(q);
  const [error, setError] = useState<unknown>();
  const pick = (mine: boolean) =>
    choose.mutate(mine, { onSuccess: () => notify(mine ? tr("Quedó el de este dispositivo") : tr("Quedó el de Keel")), onError: setError });
  const side = (name: string, m: Transaction) => {
    const v = describeIt(m);
    return (
      <div className="line">
        <span>
          {name}
          <span className="status muted">
            {v.title}, <Day date={m.date} />, {v.title === v.category ? v.account : `${v.category}, ${v.account}`}
          </span>
        </span>
        <Amount value={v.amount} currency={v.currency} signed={v.signed} />
      </div>
    );
  };
  return (
    <div className="change-notice" role="group" aria-label={tr("Dos versiones del mismo movimiento")}>
      <p>{tr("Este movimiento se cambió aquí y también desde otro dispositivo. ¿Cuál queda?")}</p>
      <div className="versions">
        {side(tr("Este dispositivo"), asTransaction(q.input))}
        {side(tr("Keel"), theirs)}
      </div>
      {error !== undefined && (
        <p className="error" role="alert">
          {messageOf(error)}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button" disabled={choose.isPending} onClick={() => pick(true)}>
          {tr("Dejar el de este dispositivo")}
        </button>
        <button type="button" className="button" disabled={choose.isPending} onClick={() => pick(false)}>
          {tr("Dejar el de Keel")}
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
          ? tr("Este navegador no puede abrir Keel sin conexión.")
          : tr("Para instalar Keel y abrirlo sin conexión hace falta entrar por HTTPS. Si se cae la red con Keel abierto, puedes seguir registrando.")
        : installed === "preparing"
          ? tr("Preparando Keel para abrir sin conexión…")
          : tr("Listo para abrir sin conexión. Puedes instalarlo desde el menú del navegador.")}
    </p>
  );
}
