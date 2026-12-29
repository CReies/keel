import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import type { Totals } from "../model/cards.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** Whether what is in the accounts, once it is known, covers the minimums. */
export function ToPay({ totals: t, have }: { totals: Totals; have: number | undefined }) {
  if (!t.minimum) return <p className="to-pay">{tr("No tienes pagos mínimos pendientes.")}</p>;
  const several = t.ready.filter((c) => c.status!.due).length > 1;
  const amount = <strong><Amount value={t.minimum} currency={t.currency} /></strong>;
  const date = t.due && <Day date={t.due} />;
  const own = <strong><Amount value={have ?? 0} currency={t.currency} /></strong>;
  return (
    <p className="to-pay">
      {t.overdue && <><strong className="error">{tr("Hay un pago vencido.")}</strong>{" "}</>}
      {!date && rich("De lo usado, debes pagar {amount}.", { amount })}
      {date && rich(several ? "De lo usado, debes pagar {amount}; el primer pago vence el {date}." : "De lo usado, debes pagar {amount} hasta el {date}.", { amount, date })}
      {have !== undefined && (
        <>
          {" "}
          {have >= t.minimum ? rich("Tienes {amount} en cuentas, te alcanza.", { amount: own }) : rich("Tienes {amount} en cuentas, no te alcanza.", { amount: own })}
        </>
      )}
    </p>
  );
}
