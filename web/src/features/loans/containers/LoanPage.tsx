import { LoanTerm } from "../../../shared/ui/blocks/LoanTerm.tsx";
import { useState } from "react";
import type { Loan } from "../../../api/types/loans/Loan";
import { relativeDay, today } from "../../../shared/lib/dates.ts";
import { formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { DeleteButton } from "../../../shared/ui/blocks/DeleteButton.tsx";
import { Failure, Loading, Missing } from "../../../shared/ui/blocks/states.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Pair } from "../../../shared/ui/elements/Pair.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { useChangeLoan, useDeleteLoan, useLoans } from "../facades/loans.ts";
import { loanTotal, situationOf } from "../model/loans.ts";
import { NextStep } from "../ui/NextStep.tsx";
import { EditLoanSheet } from "./EditLoanSheet.tsx";
import { MovementRow } from "./MovementRow.tsx";
import { PaymentSheet } from "./PaymentSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function LoanPage() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useLoans();
  if (q.isPending) return <Loading title={tr("Préstamo")} />;
  if (q.isError) return <Failure title={tr("Préstamo")} error={q.error} onRetry={() => void q.refetch()} />;
  const loan = q.data.find((l) => l.id === id);
  if (!loan) return <Missing title={tr("Préstamo")} text={tr("Ese préstamo no existe.")} href="/prestamos" back={tr("Ver préstamos")} />;
  return <Page key={loan.id} loan={loan} />;
}

function Page({ loan: l }: { loan: Loan }) {
  const [sheet, setSheet] = useState<"edit" | "pay" | null>(null);
  const edit = useChangeLoan(l.id);
  const remove = useDeleteLoan(l);
  const close = () => setSheet(null);
  const archive = (archived: boolean) =>
    edit.mutate(
      { version: l.version, name: l.name, annual: l.annual, due: l.due, installment: null, archived },
      { onError: notifyError, onSuccess: () => notify(archived ? tr("Préstamo archivado") : tr("Préstamo reactivado")) },
    );
  return (
    <>
      <Link className="back" href="/prestamos">
        {tr("Préstamos")}
      </Link>
      <header className="head">
        <h1>{l.name}</h1>
        <div className="steps">
          <Link className="button quiet" href={`/cuenta?id=${l.id}`}>
            {tr("Cuadrar")}
          </Link>
          {!l.archived && (
            <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
              {tr("Editar")}
            </button>
          )}
        </div>
      </header>
      <BigFigure className="grand-total" value={l.owed} currency={l.currency} />
      <Progress value={l.repaid} of={loanTotal(l)} />
      <p>
        {situationOf(l)}
        {l.owed > 0 && l.due && (
          <>
            {" "}
            {rich(l.due < today() ? "Debía terminar el {date}, {when}." : "Termina el {date}, {when}.", { date: <Day date={l.due} />, when: relativeDay(l.due, today()) })}
          </>
        )}
      </p>
      <LoanTerm loan={l} />
      <dl className="figures">
        <Pair name={tr("Pagado")}>
          <Amount value={l.repaid} currency={l.currency} />
        </Pair>
        <Pair name={tr("Intereses")}>
          <Amount value={l.interest} currency={l.currency} />
        </Pair>
        {l.annual && <Pair name={tr("Tasa E.A.")}>{formatDecimal(l.annual)} %</Pair>}
      </dl>
      <div className="actions">
        <NextStep loan={l} pending={edit.isPending} onPay={() => setSheet("pay")} onArchive={archive} />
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
        <h2 id="t-history">{tr("Movimientos")}</h2>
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
