import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import type { Totals } from "../model/cards.ts";

/** Whether what is in the accounts, once it is known, covers the minimums. */
export function ToPay({ totals: t, have }: { totals: Totals; have: number | undefined }) {
  if (!t.minimum) return <p className="to-pay">No tienes pagos mínimos pendientes.</p>;
  const several = t.ready.filter((c) => c.status!.due).length > 1;
  return (
    <p className="to-pay">
      {t.overdue && <strong className="error">Hay un pago vencido. </strong>}
      De lo usado, debes pagar <strong><Amount value={t.minimum} currency={t.currency} /></strong>
      {t.due && (
        <>
          {several ? "; el primer pago vence el " : " hasta el "}
          <Day date={t.due} />
        </>
      )}
      .
      {have !== undefined && (
        <>
          {" "}Tienes <strong><Amount value={have} currency={t.currency} /></strong> en cuentas, {have >= t.minimum ? "te alcanza" : "no te alcanza"}.
        </>
      )}
    </p>
  );
}
