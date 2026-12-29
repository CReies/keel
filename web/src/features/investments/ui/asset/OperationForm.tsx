import { useState, type FormEvent } from "react";
import type { AssetDetail } from "../../../../api/types/investments/AssetDetail";
import type { ExchangeRate } from "../../../../api/types/investments/ExchangeRate";
import type { OperationInput } from "../../../../api/types/investments/OperationInput";
import type { OperationKind } from "../../../../api/types/investments/OperationKind";
import type { OperationView } from "../../../../api/types/investments/OperationView";
import { shortDate } from "../../../../shared/lib/dates.ts";
import { formatDecimal, parseDecimal } from "../../../../shared/lib/money/decimal.ts";
import { format, parseAmount, toInput } from "../../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../../shared/ui/blocks/AmountInput.tsx";
import { DecimalField } from "../../../../shared/ui/blocks/DecimalField.tsx";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { inCurrency, priceOf, priceOn, unitsFor } from "../../model/investments.ts";
import { currencyTitle, oneName, signOf } from "../../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../../shared/lib/region.ts";
import { tr } from "../../../../shared/language/tr.ts";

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
    amount: value === null || (!value && kind !== "buy") ? tr("Escribe el monto.") : undefined,
    units: kind !== "dividend" && (!count || count === "0") ? tr("Escribe cuántas unidades.") : undefined,
    fee: cost === null ? tr("Ese monto no se puede leer.") : undefined,
    fx: fx.trim() && !parseDecimal(fx) ? tr("Esa tasa no se puede leer.") : undefined,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);
  const each = value && count && count !== "0" ? tr("Cada una a {amount}.", { amount: format(priceOf(value, count), asset.currency) }) : undefined;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    p.onSubmit({ units: count!, amount: value!, fee: cost!, fx: parseDecimal(fx) });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field className="large" label={tr("Monto en {inCurrency}", { inCurrency: inCurrency(asset.currency) })} error={shown(errors.amount)} help={kind === "buy" ? tr("Sin la comisión.") : undefined}>
        {(a) => <AmountInput {...a} currency={asset.currency} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <PastDate label={tr("Fecha")} value={date} onChange={onDate} />
      {kind !== "dividend" && (
        <DecimalField
          label={tr("Unidades")}
          value={units}
          onChange={setUnits}
          error={shown(errors.units)}
          help={!units.trim() && computed ? tr("Si lo dejas vacío, {number}: la unidad valía {signOf}\u00a0{number2} el {date}.", { number: formatDecimal(computed), signOf: signOf(asset.currency), number2: formatDecimal(known!.price), date: shortDate(known!.date) }) : each}
        />
      )}
      <Field label={kind === "dividend" ? tr("Retención") : tr("Comisión")} error={shown(errors.fee)}>
        {(a) => <AmountInput {...a} currency={asset.currency} value={fee} onChange={setFee} placeholder="0" />}
      </Field>
      {asset.currency !== mainCurrency() && (
        <DecimalField
          label={tr("{currencyTitle} por {oneName}", { currencyTitle: currencyTitle(mainCurrency()), oneName: oneName(asset.currency) })}
          value={fx}
          onChange={setFx}
          error={shown(errors.fx)}
          help={rate ? tr("Si lo dejas vacío, {number} del {date}.", { number: formatDecimal(rate.rate), date: shortDate(rate.date) }) : tr("Sin ella no se puede separar lo que ganó la moneda.")}
        />
      )}
      <SheetFoot error={p.error} pending={p.pending} label={tr("Guardar")}>
        {o && (
          <button type="button" className="button danger" disabled={p.removing} onClick={p.onDelete}>
            {tr("Eliminar")}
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
