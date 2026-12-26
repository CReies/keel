import { useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts, useGoals } from "../api/queries.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Goal } from "../api/types/Goal";
import type { GoalAccount } from "../api/types/GoalAccount";
import { accountPath } from "../accounts/model.ts";
import { DeleteButton } from "../shared/ui/blocks/DeleteButton.tsx";
import { formatDecimal } from "../shared/lib/decimal.ts";
import { shortDate } from "../shared/lib/dates.ts";
import { Progress } from "../shared/ui/elements/Progress.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { navigate, useSearch } from "../shared/lib/route.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { BigFigure } from "../shared/ui/elements/BigFigure.tsx";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { GoalStatus } from "./Goals.tsx";
import { stageName } from "./model.ts";
import { CloseSheet, GoalSheet, SharesSheet } from "./GoalSheets.tsx";

export function GoalPage() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useGoals();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const goal = [...q.data.goals, ...q.data.closed].find((g) => g.id === id);
  if (!goal) {
    return (
      <div className="empty">
        <p>Ese objetivo no existe.</p>
        <Link className="button" href="/objetivos">
          Ver objetivos
        </Link>
      </div>
    );
  }
  return <Page key={goal.id} goal={goal} accounts={q.data.accounts.filter((a) => a.currency === goal.currency)} />;
}

/** Each stop up to the target, and which ones are already there. */
function Stages({ goal: g }: { goal: Goal }) {
  const last = { months: g.months, amount: g.target, reached: g.missing === 0 };
  function label(m: Goal["milestones"][number]) {
    if (m.months) return stageName(m, g.currency);
    return m === last ? "Meta" : <Amount value={m.amount} currency={g.currency} />;
  }
  return (
    <section className="holding" aria-labelledby="t-stages">
      <h2 id="t-stages">Etapas</h2>
      <ol className="breakdown">
        {[...g.milestones, last].map((m) => (
          <li key={m.amount}>
            <span>
              {label(m)}
              {m.reached ? (
                <span className="status matches">Lista</span>
              ) : (
                <span className="status muted">
                  Faltan <Amount value={m.amount - g.saved} currency={g.currency} />
                </span>
              )}
            </span>
            {(m.months || m === last) && <Amount value={m.amount} currency={g.currency} />}
          </li>
        ))}
      </ol>
    </section>
  );
}

function Page({ goal: g, accounts }: { goal: Goal; accounts: GoalAccount[] }) {
  const [sheet, setSheet] = useState<"edit" | "shares" | "close" | null>(null);
  const { data: all = [] } = useAccounts();
  const reopen = useWrite(() => request<Goal>("DELETE", `/goals/${g.id}/closing`));
  const remove = useWrite(() => request<null>("DELETE", `/goals/${g.id}?version=${g.version}`));
  const close = () => setSheet(null);
  const { closing } = g;
  return (
    <>
      <Link className="back" href="/objetivos">
        Objetivos
      </Link>
      <header className="head">
        <h1>{g.name}</h1>
        {!closing && (
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            Editar
          </button>
        )}
      </header>
      <BigFigure className="grand-total" value={closing?.amount ?? g.saved} currency={g.currency} />
      {closing ? (
        <p>
          Es lo que tenías ahorrado al terminar, el {shortDate(closing.date)}.
          {closing.spent !== null && (
            <>
              {" "}
              La compra costó <Amount value={closing.spent} currency={g.currency} />.
            </>
          )}
        </p>
      ) : (
        <>
          <Progress value={g.saved} of={g.target} marks={g.milestones.map((m) => m.amount)} />
          <GoalStatus goal={g} />
          {g.milestones.length > 0 && <Stages goal={g} />}
        </>
      )}
      {!closing && (
        <section className="holding" aria-labelledby="t-places">
          <h2 id="t-places">Dónde está</h2>
          <ul className="breakdown">
            {g.places.map((p) => {
              const account = all.find((a) => a.id === p.account_id);
              return (
                <li key={p.account_id}>
                  <span>
                    {account && <Link href={accountPath(account)}>{account.name}</Link>}
                    {p.share.by === "percent" && <span className="muted"> {formatDecimal(p.share.percent)} %</span>}
                    {p.covered < p.wanted && (
                      <span className="status error">
                        Le asignaste <Amount value={p.wanted} currency={g.currency} />
                      </span>
                    )}
                  </span>
                  <Amount value={p.covered} currency={g.currency} />
                </li>
              );
            })}
          </ul>
          {!g.places.length && <p className="muted">Todavía no has dicho qué dinero es para este objetivo.</p>}
        </section>
      )}
      <div className="actions">
        {closing ? (
          <button
            type="button"
            className="button"
            disabled={reopen.isPending}
            onClick={() => reopen.mutate(undefined, { onError: notifyError, onSuccess: () => notify("Objetivo abierto de nuevo") })}
          >
            Volver a abrir
          </button>
        ) : (
          <>
            <button type="button" className={g.places.length ? "button" : "button strong"} disabled={!accounts.length} onClick={() => setSheet("shares")}>
              {g.places.length ? "Cambiar el reparto" : "Asignar dinero"}
            </button>
            <button type="button" className="button" onClick={() => setSheet("close")}>
              Terminar
            </button>
          </>
        )}
        <DeleteButton
          name={g.name}
          pending={remove.isPending}
          onConfirm={() =>
            // The page is gone once it refreshes: this hangs from the promise, which outlives it.
            void remove.mutateAsync(undefined).then(() => {
              navigate("/objetivos", { replace: true });
              notify(`${g.name} eliminado`);
            }, notifyError)
          }
        />
      </div>
      <GoalSheet goal={g} open={sheet === "edit"} onClose={close} />
      <SharesSheet goal={g} accounts={accounts} open={sheet === "shares"} onClose={close} />
      <CloseSheet goal={g} open={sheet === "close"} onClose={close} />
    </>
  );
}
