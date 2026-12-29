import type { Loan } from "../../../api/types/loans/Loan";
import { tr } from "../../../shared/language/tr.ts";

type Props = { loan: Loan; pending: boolean; onPay: () => void; onArchive: (archived: boolean) => void };

/** What can be done with a loan: pay it and, once paid, put it away. */
export function NextStep({ loan: l, pending, onPay, onArchive }: Props) {
  if (l.archived) {
    return (
      <button type="button" className="button" disabled={pending} onClick={() => onArchive(false)}>
        {tr("Reactivar")}
      </button>
    );
  }
  if (l.owed > 0) {
    return (
      <button type="button" className="button strong" onClick={onPay}>
        {tr("Registrar abono")}
      </button>
    );
  }
  if (l.owed < 0) return null;
  return (
    <button type="button" className="button" disabled={pending} onClick={() => onArchive(true)}>
      {tr("Archivar")}
    </button>
  );
}
