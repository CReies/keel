import { useState } from "react";
import type { Account } from "../../../../api/types/accounts/Account";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { Place } from "../../../../api/types/investments/Place";
import { newId } from "../../../../shared/lib/id.ts";
import { parseAmount } from "../../../../shared/lib/money/money.ts";
import { navigate } from "../../../../shared/lib/route.ts";
import { notify } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useChangeCdt, useCreateCdt, useRenewCdt } from "../../facades/cdts.ts";
import { cdtPath } from "../../model/investments.ts";
import { termsOf, type TermsDraft, type TermsMode } from "../../model/terms.ts";
import { TermsForm } from "../../ui/cdt/TermsForm.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { cdt?: CdtView; account?: string | undefined; mode: TermsMode; onClose: () => void };

const TITLE: Record<TermsMode, string> = { add: tr("Agregar CDT"), edit: tr("Editar CDT"), renew: tr("Renovar CDT") };
const EDITORS = { add: Add, edit: Edit, renew: Renew };

/** Opens one, corrects it or renews it. */
export function CdtSheet({ open, ...p }: Props & { open: boolean }) {
  const Editor = EDITORS[p.mode];
  return (
    <Sheet title={TITLE[p.mode]} open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Add({ account, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const [ids] = useState(() => ({ cdt: newId(), transaction: newId() }));
  const { mutate, isPending, error } = useCreateCdt();
  const save = (d: TermsDraft, place: Place, from: Account | undefined) =>
    mutate(
      { id: ids.cdt, name: d.name.trim(), terms: termsOf(d), place, funding: from ? { transaction_id: ids.transaction, account_id: from.id, charges_gmf: from.charges_gmf } : null },
      {
        onSuccess(saved) {
          onClose();
          notify(tr("CDT agregado"));
          navigate(cdtPath(saved.id));
        },
      },
    );
  return <TermsForm mode="add" account={account} accounts={accounts} pending={isPending} error={error} onSubmit={save} />;
}

function Edit({ cdt, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const { mutate, isPending, error } = useChangeCdt(cdt!.id);
  const save = (d: TermsDraft) =>
    mutate(
      { name: d.name.trim(), terms: termsOf(d), version: cdt!.version },
      {
        onSuccess() {
          onClose();
          notify(tr("CDT guardado"));
        },
      },
    );
  return <TermsForm mode="edit" cdt={cdt} accounts={accounts} pending={isPending} error={error} onSubmit={save} />;
}

function Renew({ cdt, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const [id] = useState(newId);
  const { mutate, isPending, error } = useRenewCdt(cdt!.id);
  const save = (d: TermsDraft) =>
    mutate(
      { id, name: d.name.trim(), terms: termsOf(d), date: d.opened, amount: parseAmount(d.received) ?? 0 },
      {
        onSuccess(saved) {
          onClose();
          notify(tr("CDT renovado"));
          navigate(cdtPath(saved.id));
        },
      },
    );
  return <TermsForm mode="renew" cdt={cdt} accounts={accounts} pending={isPending} error={error} onSubmit={save} />;
}
