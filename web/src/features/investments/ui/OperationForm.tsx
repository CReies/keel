import { useState, type FormEvent } from "react";
import type { AssetDetail } from "../../../api/types/AssetDetail";
import type { ExchangeRate } from "../../../api/types/ExchangeRate";
import type { OperationInput } from "../../../api/types/OperationInput";
import type { OperationKind } from "../../../api/types/OperationKind";
import type { OperationView } from "../../../api/types/OperationView";
import { shortDate } from "../../../shared/lib/dates.ts";
import { formatDecimal, parseDecimal } from "../../../shared/lib/decimal.ts";
import { format, parseAmount, toInput } from "../../../shared/lib/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { DecimalField } from "../../../shared/ui/blocks/DecimalField.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { inCurrency, priceOf, priceOn, unitsFor } from "../model/investments.ts";
import { currencyTitle, oneName, signOf } from "../../../shared/lib/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";

type Props = {
  detail: AssetDetail;
  operation: OperationView | undefined;
  kind: OperationKind;
  date: string;
  onDate: (date: string) => void;
  /** Of the currency of the asset on that date. */
  rate: ExchangeRate | undefined;
  pending: boolean;
  removing: boolean;
  error: unknown;
  onSubmit: (d: Omit<OperationInput, "id" | "version" | "date" | "kind">) => void;
  onDelete: () => void;
};

export function OperationForm({ detail: { asset, prices }, operation: o, kind, date, onDate, rate, ...p }: Props) {
  const [amount, setAmount] = useState(o ? toInput(o.amount) : "");
  const [units, setUnits] = useState(o ? formatDecimal(o.units) : "");
  const [fee, setFee] = useState(o?.fee ? toInput(o.fee) : "");
  const [fx, setFx] = useState(o?.fx ? formatDecimal(o.fx) : "");
  const [submitted, setSubmitted] = useState(false);

  const value = parseAmount(amount);
  const known = asset.kind === "fund" ? priceOn(prices, date) : undefined;
  const computed = known && value ? unitsFor(value, known.price) : undefined;
  const count = countOf(kind, units, computed);
  const cost = fee.trim() ? parseAmount(fee) : 0;
  const errors = {
    amount: value === null || (!value && kind !== "buy") ? "Escribe el monto." : undefined,
    units: kind !== "dividend" && (!count || count === "0") ? "Escribe cuántas unidades." : undefined,
    fee: cost === null ? "Ese monto no se puede leer." : undefined,
    fx: fx.trim() && !parseDecimal(fx) ? "Esa tasa no se puede leer." : undefined,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);
  const each = value && count && count !== "0" ? `Cada una a ${format(priceOf(value, count), asset.currency)}.` : undefined;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    p.onSubmit({ units: count!, amount: value!, fee: cost!, fx: parseDecimal(fx) });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field className="large" label={`Monto en ${inCurrency(asset.currency)}`} error={shown(errors.amount)} help={kind === "buy" ? "Sin la comisión." : undefined}>
        {(a) => <AmountInput {...a} currency={asset.currency} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <PastDate label="Fecha" value={date} onChange={onDate} />
      {kind !== "dividend" && (
        <DecimalField
          label="Unidades"
          value={units}
          onChange={setUnits}
          error={shown(errors.units)}
          help={!units.trim() && computed ? `Si lo dejas vacío, ${formatDecimal(computed)}: la unidad valía ${signOf(asset.currency)}\u00a0${formatDecimal(known!.price)} el ${shortDate(known!.date)}.` : each}
        />
      )}
      <Field label={kind === "dividend" ? "Retención" : "Comisión"} error={shown(errors.fee)}>
        {(a) => <AmountInput {...a} currency={asset.currency} value={fee} onChange={setFee} placeholder="0" />}
      </Field>
      {asset.currency !== mainCurrency() && (
        <DecimalField
          label={`${currencyTitle(mainCurrency())} por ${oneName(asset.currency)}`}
          value={fx}
          onChange={setFx}
          error={shown(errors.fx)}
          help={rate ? `Si lo dejas vacío, ${formatDecimal(rate.rate)} del ${shortDate(rate.date)}.` : "Sin ella no se puede separar lo que ganó la moneda."}
        />
      )}
      <SheetFoot error={p.error} pending={p.pending} label="Guardar">
        {o && (
          <button type="button" className="button danger" disabled={p.removing} onClick={p.onDelete}>
            Eliminar
          </button>
        )}
      </SheetFoot>
    </form>
  );
}

/** The units typed or, without them, the ones the amount buys. */
function countOf(kind: OperationKind, units: string, computed: string | undefined): string | null {
  if (kind === "dividend") return "0";
  return units.trim() ? parseDecimal(units) : (computed ?? null);
}
