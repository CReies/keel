import { useState, type FormEvent } from "react";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalAccount } from "../../../api/types/goals/GoalAccount";
import type { GoalShare } from "../../../api/types/goals/GoalShare";
import { format } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { draftOfShare, readShares, shareError, type ShareDraft } from "../model/goals.ts";
import { tr } from "../../../shared/language/tr.ts";

type Props = { goal: Goal; accounts: GoalAccount[]; pending: boolean; error: unknown; onSubmit: (shares: GoalShare[]) => void };

export function SharesForm({ goal: g, accounts, pending, error, onSubmit }: Props) {
  const placeIn = (a: GoalAccount) => g.places.find((p) => p.account_id === a.account_id);
  const [drafts, setDrafts] = useState<Record<string, ShareDraft>>(() => Object.fromEntries(accounts.map((a) => [a.account_id, draftOfShare(placeIn(a)?.share)])));
  const [submitted, setSubmitted] = useState(false);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    const shares = readShares(drafts);
    if (shares) onSubmit(shares);
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <p className="muted">{tr("El dinero se queda en su cuenta. Con un porcentaje, el objetivo crece con ella.")}</p>
      {accounts.map((a) => {
        const draft = drafts[a.account_id] ?? draftOfShare(undefined);
        return (
          <ShareRow
            key={a.account_id}
            account={a}
            draft={draft}
            most={a.free + (placeIn(a)?.covered ?? 0)}
            error={submitted ? shareError(draft) : undefined}
            onChange={(d) => setDrafts({ ...drafts, [a.account_id]: d })}
          />
        );
      })}
      <SheetFoot error={error} pending={pending} label={tr("Guardar reparto")} />
    </form>
  );
}

type RowProps = { account: GoalAccount; draft: ShareDraft; most: number; error: string | undefined; onChange: (d: ShareDraft) => void };

const ShareRow = ({ account: a, draft: d, most, error, onChange }: RowProps) => (
  <div className="share">
    <Field label={a.name} help={tr("Puedes asignar hasta {amount}.", { amount: format(most, a.currency) })} error={error}>
      {(f) =>
        d.by === "amount" ? (
          <AmountInput {...f} currency={a.currency} value={d.text} onChange={(text) => onChange({ ...d, text })} placeholder="0" />
        ) : (
          <input {...f} value={d.text} inputMode="decimal" autoComplete="off" placeholder="0" onChange={(e) => onChange({ ...d, text: e.target.value })} />
        )
      }
    </Field>
    <select aria-label={tr("Cómo asignar de {name}", { name: a.name })} value={d.by} onChange={(e) => onChange({ by: e.target.value as ShareDraft["by"], text: "" })}>
      <option value="amount">{tr("Monto")}</option>
      <option value="percent">%</option>
    </select>
  </div>
);
