import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts, useLoans } from "../api/queries.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Loan } from "../api/types/Loan";
import type { LoanEdit } from "../api/types/LoanEdit";
import type { LoanMovement } from "../api/types/LoanMovement";
import { DeleteButton } from "../shared/ui/blocks/DeleteButton.tsx";
import { formatDecimal } from "../shared/lib/decimal.ts";
import { relativeDay, shortDate, today } from "../shared/lib/dates.ts";
import { Progress } from "../shared/ui/elements/Progress.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../shared/lib/route.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { EditLoanSheet, InterestSheet, PaymentSheet } from "./LoanSheets.tsx";
import { LoanTerm } from "./LoanTerm.tsx";
import { loanTotal, movementName } from "./model.ts";

export function LoanPage() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useLoans();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const loan = q.data.find((l) => l.id === id);
  if (!loan) {
    return (
      <div className="empty">
        <p>Ese préstamo no existe.</p>
        <Link className="button" href="/prestamos">
          Ver préstamos
        </Link>
      </div>
    );
  }
  return <Page key={loan.id} loan={loan} />;
}

function Page({ loan: l }: { loan: Loan }) {
  const [sheet, setSheet] = useState<"edit" | "pay" | null>(null);
  const edit = useWrite((d: LoanEdit) => request<Loan>("PUT", `/loans/${l.id}`, d));
  const remove = useWrite(() => request<null>("DELETE", `/loans/${l.id}?version=${l.version}`));
  const close = () => setSheet(null);
  const borrowed = l.direction === "borrowed";
  const archive = (archived: boolean) =>
    edit.mutate(
      { version: l.version, name: l.name, annual: l.annual, due: l.due, installment: null, archived },
      { onError: notifyError, onSuccess: () => notify(archived ? "Préstamo archivado" : "Préstamo reactivado") },
    );
  return (
    <>
      <Link className="back" href="/prestamos">
        Préstamos
      </Link>
      <header className="head">
        <h1>{l.name}</h1>
        <div className="steps">
          <Link className="button quiet" href={`/cuenta?id=${l.id}`}>
            Cuadrar
          </Link>
          {!l.archived && (
            <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
              Editar
            </button>
          )}
        </div>
      </header>
      <BigFigure className="grand-total" value={l.owed} currency={l.currency} />
      <Progress value={l.repaid} of={loanTotal(l)} />
      <p>
        {l.owed > 0 ? (borrowed ? "Es lo que debes." : "Es lo que te deben.") : "Está pagado."}
        {l.owed > 0 && l.due && ` ${l.due < today() ? "Debía terminar" : "Termina"} el ${shortDate(l.due)}, ${relativeDay(l.due, today())}.`}
      </p>
      <LoanTerm loan={l} />
      <dl className="figures">
        <div>
          <dt>Pagado</dt>
          <dd>
            <Amount value={l.repaid} currency={l.currency} />
          </dd>
        </div>
        <div>
          <dt>Intereses</dt>
          <dd>
            <Amount value={l.interest} currency={l.currency} />
          </dd>
        </div>
        {l.annual && (
          <div>
            <dt>Tasa E.A.</dt>
            <dd>{formatDecimal(l.annual)} %</dd>
          </div>
        )}
      </dl>
      <div className="actions">
        {l.archived ? (
          <button type="button" className="button" disabled={edit.isPending} onClick={() => archive(false)}>
            Reactivar
          </button>
        ) : l.owed > 0 ? (
          <button type="button" className="button strong" onClick={() => setSheet("pay")}>
            Registrar abono
          </button>
        ) : (
          l.owed === 0 && (
            <button type="button" className="button" disabled={edit.isPending} onClick={() => archive(true)}>
              Archivar
            </button>
          )
        )}
        {l.untouched && (
          <DeleteButton
            name={l.name}
            pending={remove.isPending}
            onConfirm={() =>
              // The page is gone once it refreshes: this hangs from the promise, which outlives it.
              void remove.mutateAsync(undefined).then(() => {
                navigate("/prestamos", { replace: true });
                notify(`${l.name} eliminado`);
              }, notifyError)
            }
          />
        )}
      </div>
      <section className="holding" aria-labelledby="t-history">
        <h2 id="t-history">Movimientos</h2>
        <ul>
          {l.movements.map((m) => (
            <MovementRow key={m.transaction_id} loan={l} movement={m} />
          ))}
        </ul>
      </section>
      <EditLoanSheet loan={l} open={sheet === "edit"} onClose={close} />
      <PaymentSheet loan={l} open={sheet === "pay"} onClose={close} />
    </>
  );
}

function MovementRow({ loan: l, movement: m }: { loan: Loan; movement: LoanMovement }) {
  const { data: accounts = [] } = useAccounts();
  const [open, setOpen] = useState(false);
  const forget = useWrite(() => request<Loan>("DELETE", `/loans/${l.id}/payments/${m.transaction_id}`));
  const account = accounts.find((a) => a.id === m.account_id)?.name;
  return (
    <li className="agenda-row">
      <div>
        <span>{movementName(m)}</span>
        <p className="muted">
          {shortDate(m.date)}
          {account && `, ${account}`}
          {m.interest > 0 && (
            <>
              . Intereses: <Amount value={m.interest} currency={l.currency} />
            </>
          )}
        </p>
      </div>
      <Amount value={m.amount} currency={l.currency} signed={m.kind === "adjustment"} />
      {m.kind === "payment" && !l.archived && (
        <div className="row-actions">
          <button type="button" className="button quiet" aria-label={`Intereses del abono del ${shortDate(m.date)}`} onClick={() => setOpen(true)}>
            Intereses
          </button>
          <button
            type="button"
            className="button quiet"
            disabled={forget.isPending}
            aria-label={`Quitar el abono del ${shortDate(m.date)}`}
            onClick={() => void forget.mutateAsync(undefined).then(() => notify("Abono quitado"), notifyError)}
          >
            Quitar
          </button>
          <InterestSheet loan={l} movement={m} open={open} onClose={() => setOpen(false)} />
        </div>
      )}
    </li>
  );
}
