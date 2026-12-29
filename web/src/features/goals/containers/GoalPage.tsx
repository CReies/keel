import { Stages } from "../ui/Stages.tsx";
import { useState } from "react";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalAccount } from "../../../api/types/goals/GoalAccount";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { DeleteButton } from "../../../shared/ui/blocks/DeleteButton.tsx";
import { Failure, Loading, Missing } from "../../../shared/ui/blocks/states.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { Progress } from "../../../shared/ui/elements/Progress.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useDeleteGoal, useGoals, useReopenGoal } from "../facades/goals.ts";
import { Ending } from "../ui/Ending.tsx";
import { GoalPlaces } from "../ui/GoalPlaces.tsx";
import { GoalStatus } from "../ui/GoalStatus.tsx";
import { CloseSheet } from "./CloseSheet.tsx";
import { GoalSheet } from "./GoalSheet.tsx";
import { SharesSheet } from "./SharesSheet.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function GoalPage() {
  const id = new URLSearchParams(useSearch()).get("id");
  const q = useGoals();
  if (q.isPending) return <Loading title={tr("Objetivo")} />;
  if (q.isError) return <Failure title={tr("Objetivo")} error={q.error} onRetry={() => void q.refetch()} />;
  const goal = [...q.data.goals, ...q.data.closed].find((g) => g.id === id);
  if (!goal) return <Missing title={tr("Objetivo")} text={tr("Ese objetivo no existe.")} href="/objetivos" back={tr("Ver objetivos")} />;
  return <Page key={goal.id} goal={goal} accounts={q.data.accounts.filter((a) => a.currency === goal.currency)} />;
}

function Page({ goal: g, accounts }: { goal: Goal; accounts: GoalAccount[] }) {
  const [sheet, setSheet] = useState<"edit" | "shares" | "close" | null>(null);
  const { data: all = [] } = useAccounts();
  const reopen = useReopenGoal(g);
  const remove = useDeleteGoal(g);
  const close = () => setSheet(null);
  const { closing } = g;
  return (
    <>
      <Link className="back" href="/objetivos">
        {tr("Objetivos")}
      </Link>
      <header className="head">
        <h1>{g.name}</h1>
        {!closing && (
          <button type="button" className="button quiet" onClick={() => setSheet("edit")}>
            {tr("Editar")}
          </button>
        )}
      </header>
      <BigFigure className="grand-total" value={closing?.amount ?? g.saved} currency={g.currency} />
      {closing ? (
        <Ending closing={closing} currency={g.currency} />
      ) : (
        <>
          <Progress value={g.saved} of={g.target} marks={g.milestones.map((m) => m.amount)} />
          <GoalStatus goal={g} />
          {g.milestones.length > 0 && <Stages goal={g} />}
        </>
      )}
      {!closing && <GoalPlaces goal={g} accounts={all} />}
      <div className="actions">
        {closing ? (
          <button
            type="button"
            className="button"
            disabled={reopen.isPending}
            onClick={() => reopen.mutate(undefined, { onError: notifyError, onSuccess: () => notify(tr("Objetivo abierto de nuevo")) })}
          >
            {tr("Volver a abrir")}
          </button>
        ) : (
          <>
            <button type="button" className={g.places.length ? "button" : "button strong"} disabled={!accounts.length} onClick={() => setSheet("shares")}>
              {g.places.length ? tr("Cambiar el reparto") : tr("Asignar dinero")}
            </button>
            <button type="button" className="button" onClick={() => setSheet("close")}>
              {tr("Terminar")}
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
