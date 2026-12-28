import { useState } from "react";
import type { CardCutoff } from "../../../api/types/CardCutoff";
import type { Currency } from "../../../api/types/Currency";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useDeleteStatement, useRecordCosts } from "../facades/cards.ts";
import { missingText } from "../model/cards.ts";
import { BreakdownList } from "../ui/BreakdownList.tsx";
import { Difference } from "../ui/Difference.tsx";
import { Figures } from "../ui/Figures.tsx";
import { StatementSheet } from "./StatementSheet.tsx";

/** The bank's figures rule when known. Keel's stay next to them with the difference. */
export function CutoffDetail({ id, cutoff: { bill, real, unrecorded }, currency, pending }: { id: string; cutoff: CardCutoff; currency: Currency; pending?: number }) {
  const [typing, setTyping] = useState(false);
  const record = useRecordCosts(id, bill.cutoff);
  const remove = useDeleteStatement(id, bill.cutoff);
  const shown = real ?? bill;
  const missing = missingText(bill.missing_rates);
  return (
    <div className="cutoff">
      <p className="muted">
        <Day date={bill.cutoff} />. {real ? "Valores del extracto." : "Calculado por Keel."}
      </p>
      <Figures minimum={shown.minimum} total={shown.total} due={shown.due} currency={currency} />
      {pending !== undefined && (
        <p className={pending ? "" : "matches"}>
          {pending ? (
            <>
              Falta pagar <strong><Amount value={pending} currency={currency} /></strong> del mínimo.
            </>
          ) : (
            "El mínimo está pagado."
          )}
        </p>
      )}
      {real?.alternative ? (
        <p className="muted">
          Con <Amount value={real.alternative} currency={currency} /> evitas la mora, según el banco.
        </p>
      ) : null}
      {real ? (
        <details>
          <summary>Comparar con lo calculado</summary>
          <Difference bill={bill} real={real} currency={currency} />
          <h3>Desglose calculado</h3>
          <BreakdownList breakdown={bill.breakdown} currency={currency} />
        </details>
      ) : (
        <BreakdownList breakdown={bill.breakdown} currency={currency} />
      )}
      {missing && !real && <p className="help">{missing}</p>}
      <div className="actions">
        {unrecorded > 0 && (
          <button
            type="button"
            className="button"
            disabled={record.isPending}
            onClick={() => record.mutate(undefined, { onSuccess: () => notify("Intereses y cargos registrados"), onError: notifyError })}
          >
            Registrar <Amount value={unrecorded} currency={currency} /> de intereses y cargos
          </button>
        )}
        {!real?.imported && (
          <button type="button" className="button" onClick={() => setTyping(true)}>
            {real ? "Corregir los valores del extracto" : "Escribir los valores del extracto"}
          </button>
        )}
        {real && !real.imported && (
          <button
            type="button"
            className="button quiet"
            disabled={remove.isPending}
            onClick={() => remove.mutate(undefined, { onSuccess: () => notify("Valores del extracto quitados"), onError: notifyError })}
          >
            Quitarlos
          </button>
        )}
      </div>
      <StatementSheet id={id} currency={currency} bill={bill} real={real} open={typing} onClose={() => setTyping(false)} />
    </div>
  );
}
