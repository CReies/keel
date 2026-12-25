import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { applyBatch } from "../features/transactions/services/transactions.ts";
import { useFunds } from "../features/investments/facades/investments.ts";
import { useRates } from "../features/investments/facades/rates.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { AssetDetail } from "../api/types/AssetDetail";
import type { AssetKind } from "../api/types/AssetKind";
import type { AssetView } from "../api/types/AssetView";
import type { Currency } from "../api/types/Currency";
import type { ExchangeRate } from "../api/types/ExchangeRate";
import type { OperationInput } from "../api/types/OperationInput";
import type { OperationKind } from "../api/types/OperationKind";
import type { OperationView } from "../api/types/OperationView";
import type { Transaction } from "../api/types/Transaction";
import { shortDate, today } from "../shared/lib/dates.ts";
import { useDebounced } from "../shared/lib/debounce.ts";
import { newId } from "../shared/lib/id.ts";
import { format, parseAmount, toInput } from "../shared/lib/money.ts";
import { navigate } from "../shared/lib/route.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { DecimalField } from "../shared/ui/blocks/DecimalField.tsx";
import { PastDate } from "../shared/ui/blocks/PastDate.tsx";
import { PlaceFields, placeDraft, usePlace } from "./fields.tsx";
import { SheetFoot } from "../shared/ui/blocks/SheetFoot.tsx";
import { OPERATION_NAME, assetPath, inCurrency, priceOf, priceOn, unitsFor } from "./model.ts";
import { formatDecimal, parseDecimal } from "../shared/lib/decimal.ts";

type SheetProps = { open: boolean; onClose: () => void };

/** Adds a fund or a stock, or edits one. */
export function AssetSheet(p: { asset?: AssetView; account?: string | undefined } & SheetProps) {
  return (
    <Sheet title={p.asset ? "Editar inversión" : "Agregar fondo o acción"} open={p.open} onClose={p.onClose}>
      <AssetForm {...p} />
    </Sheet>
  );
}

function AssetForm({ asset, account, onClose }: { asset?: AssetView; account?: string | undefined } & SheetProps) {
  const [id] = useState(newId);
  const [kind, setKind] = useState<AssetKind>(asset?.kind ?? "fund");
  const [name, setName] = useState(asset?.name ?? "");
  const [fund, setFund] = useState(asset?.fund_code ?? "");
  const [place, setPlace] = useState(() => placeDraft(account));
  const [submitted, setSubmitted] = useState(false);
  const { place: target, error: placeError } = usePlace(place);
  const refresh = useWrite(() => request<boolean>("POST", "/prices/refresh"));
  const save = useWrite(() => {
    const data = { name: name.trim(), kind, fund_code: (kind === "fund" && fund) || null };
    return asset
      ? request<AssetDetail>("PUT", `/assets/${asset.id}`, { ...data, version: asset.version })
      : request<AssetDetail>("POST", "/assets", { ...data, id, place: target });
  });
  const nameError = name.trim() ? undefined : "Escribe un nombre para reconocerla.";

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError || (!asset && placeError)) return;
    save.mutate(undefined, {
      onSuccess(d) {
        onClose();
        notify("Inversión guardada");
        if (d.asset.fund_code && d.asset.fund_code !== asset?.fund_code) void refresh.mutateAsync(undefined).catch(notifyError);
        if (!asset) navigate(assetPath(d.asset.id));
      },
    });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">Tipo de inversión</legend>
        {(["fund", "stock"] as const).map((k) => (
          <label key={k}>
            <input type="radio" name="asset-kind" checked={kind === k} onChange={() => setKind(k)} />
            <span>{k === "fund" ? "Fondo" : "Acción"}</span>
          </label>
        ))}
      </fieldset>
      {kind === "fund" && <FundPicker value={fund} onChange={setFund} onName={(n) => !name.trim() && setName(n)} />}
      <Field label="Nombre" error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={80} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!asset && <PlaceFields draft={place} onChange={setPlace} error={submitted ? placeError : undefined} foreign />}
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar" />
    </form>
  );
}

const tidy = (name: string) => name.replace(/^FONDO DE INVERSI[OÓ]N COLECTIVA( ABIERTO| CERRADO)?( CON PACTO DE PERMANENCIA)?( DENOMINADO)? /i, "");

/** The participation is recognized by the value of its unit, which the platform also shows. */
function FundPicker({ value, onChange, onName }: { value: string; onChange: (code: string) => void; onName: (name: string) => void }) {
  const [text, setText] = useState("");
  const settled = useDebounced(text.trim(), 300);
  const q = useFunds(settled);
  const list = settled.length > 2 ? (q.data ?? []) : [];
  return (
    <>
      <Field label="Buscar el fondo" help="Con el nombre o la entidad. Su valor se actualiza solo desde datos públicos.">
        {(a) => <input {...a} type="search" value={text} autoComplete="off" placeholder="acciones" onChange={(e) => setText(e.target.value)} />}
      </Field>
      <div role="status">
        {settled.length > 2 && q.isFetching && <p className="muted">Buscando…</p>}
        {settled.length > 2 && q.isError && <p className="error">{messageOf(q.error)}</p>}
        {settled.length > 2 && q.isSuccess && !q.isFetching && !list.length && <p className="muted">Ningún fondo coincide. Puedes escribir su precio a mano.</p>}
      </div>
      {list.length > 0 && (
        <fieldset className="funds">
          <legend className="sr-only">Participación</legend>
          {list.map((f) => (
            <label key={f.code}>
              <input
                type="radio"
                name="fund"
                checked={value === f.code}
                onChange={() => {
                  onChange(f.code);
                  onName(tidy(f.name).slice(0, 80));
                }}
              />
              <span>
                {tidy(f.name)}
                <span className="muted">
                  {f.entity}. Participación {f.participation}, unidad a {`$\u00a0${formatDecimal(f.price)}`} el {shortDate(f.date)}
                </span>
              </span>
            </label>
          ))}
        </fieldset>
      )}
      {value && (
        <button type="button" className="button quiet" onClick={() => onChange("")}>
          Mejor escribir el precio a mano
        </button>
      )}
    </>
  );
}

/** Records a purchase, a sale or a dividend, or corrects one. */
export function OperationSheet(p: { detail: AssetDetail; operation?: OperationView | undefined; kind: OperationKind } & SheetProps) {
  const names = OPERATION_NAME[p.detail.asset.kind];
  return (
    <Sheet title={p.operation ? `Editar ${names[p.kind].toLowerCase()}` : `Registrar ${names[p.kind].toLowerCase()}`} open={p.open} onClose={p.onClose}>
      <OperationForm {...p} />
    </Sheet>
  );
}

function OperationForm({ detail: { asset, prices }, operation: o, kind, onClose }: { detail: AssetDetail; operation?: OperationView | undefined; kind: OperationKind } & SheetProps) {
  const [id] = useState(() => o?.id ?? newId());
  const [date, setDate] = useState(o?.date ?? today());
  const [amount, setAmount] = useState(o ? toInput(o.amount) : "");
  const [units, setUnits] = useState(o ? formatDecimal(o.units) : "");
  const [fee, setFee] = useState(o?.fee ? toInput(o.fee) : "");
  const [fx, setFx] = useState(o?.fx ? formatDecimal(o.fx) : "");
  const [submitted, setSubmitted] = useState(false);
  const { data: rates } = useRates(date, asset.currency !== "COP");
  const path = `/assets/${asset.id}/operations`;
  const save = useWrite((d: OperationInput) => request<AssetDetail>("PUT", path, d));
  const remove = useWrite((v: { id: string; version: number }) => request<AssetDetail>("DELETE", `${path}/${v.id}?version=${v.version}`));

  const value = parseAmount(amount);
  const typed = parseDecimal(units);
  const known = asset.kind === "fund" ? priceOn(prices, date) : undefined;
  const computed = known && value ? unitsFor(value, known.price) : undefined;
  const count = kind === "dividend" ? "0" : units.trim() ? typed : (computed ?? null);
  const cost = fee.trim() ? parseAmount(fee) : 0;
  const rate = rates?.find((r) => r.currency === asset.currency);
  const names = OPERATION_NAME[asset.kind];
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
    save.mutate(
      { id, version: o?.version ?? 0, date, kind, units: count!, amount: value!, fee: cost!, fx: parseDecimal(fx) },
      {
        onSuccess() {
          onClose();
          // It was just created: its version is the first one.
          notify(`${names[kind]}: guardado`, o ? undefined : () => remove.mutateAsync({ id, version: 1 }).then(() => notify("Deshecho")));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field className="large" label={`Monto en ${inCurrency(asset.currency)}`} error={shown(errors.amount)} help={kind === "buy" ? "Sin la comisión." : undefined}>
        {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <PastDate label="Fecha" value={date} onChange={setDate} />
      {kind !== "dividend" && (
        <DecimalField
          label="Unidades"
          value={units}
          onChange={setUnits}
          error={shown(errors.units)}
          help={!units.trim() && computed ? `Si lo dejas vacío, ${formatDecimal(computed)}: la unidad valía $\u00a0${formatDecimal(known!.price)} el ${shortDate(known!.date)}.` : each}
        />
      )}
      <Field label={kind === "dividend" ? "Retención" : "Comisión"} error={shown(errors.fee)}>
        {(a) => <AmountInput {...a} value={fee} onChange={setFee} placeholder="0" />}
      </Field>
      {asset.currency !== "COP" && (
        <DecimalField
          label={`Pesos por ${asset.currency === "USD" ? "dólar" : "euro"}`}
          value={fx}
          onChange={setFx}
          error={shown(errors.fx)}
          help={rate ? `Si lo dejas vacío, ${formatDecimal(rate.rate)} del ${shortDate(rate.date)}.` : "Sin ella no se puede separar lo que ganó la moneda."}
        />
      )}
      <SheetFoot error={save.error ?? remove.error} pending={save.isPending} label="Guardar">
        {o && (
          <button
            type="button"
            className="button danger"
            disabled={remove.isPending}
            onClick={() =>
              remove.mutate(o, {
                onSuccess() {
                  onClose();
                  notify(`${names[kind]}: eliminado`, () => save.mutateAsync({ ...o, version: 0 }).then(() => notify("Recuperado")));
                },
              })
            }
          >
            Eliminar
          </button>
        )}
      </SheetFoot>
    </form>
  );
}

export function PriceSheet({ asset, open, onClose }: { asset: AssetView } & SheetProps) {
  return (
    <Sheet title="Escribir precio" open={open} onClose={onClose}>
      <ValueForm
        label={`Valor de la unidad en ${inCurrency(asset.currency)}`}
        help="Vale desde esa fecha, hasta que haya uno más nuevo."
        onDone={onClose}
        send={(date, price) => request<AssetDetail>("PUT", `/assets/${asset.id}/prices`, { date, price })}
      />
    </Sheet>
  );
}

export function RateSheet({ currency, open, onClose }: { currency: Exclude<Currency, "COP"> } & SheetProps) {
  return (
    <Sheet title="Escribir tasa" open={open} onClose={onClose}>
      <ValueForm
        label={`Pesos por ${currency === "USD" ? "dólar" : "euro"}`}
        help={currency === "USD" ? "Reemplaza la TRM de ese día." : undefined}
        onDone={onClose}
        send={(date, rate) => request<ExchangeRate[]>("PUT", "/rates", { currency, date, rate })}
      />
    </Sheet>
  );
}

function ValueForm({ label, help, send, onDone }: { label: string; help: string | undefined; send: (date: string, value: string) => Promise<unknown>; onDone: () => void }) {
  const [date, setDate] = useState(today());
  const [text, setText] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const value = parseDecimal(text);
  const valid = value && value !== "0";
  const save = useWrite((v: string) => send(date, v));
  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!valid) return;
    save.mutate(value, {
      onSuccess() {
        onDone();
        notify("Guardado");
      },
    });
  }
  return (
    <form className="form" onSubmit={submit} noValidate>
      <DecimalField label={label} value={text} onChange={setText} error={submitted && !valid ? "Escribe un valor mayor que cero." : undefined} help={help} />
      <PastDate label="Fecha" value={date} onChange={setDate} />
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar" />
    </form>
  );
}

/** The cash the platform shows: the difference is saved as an adjustment. */
export function CashSheet({ account, open, onClose }: { account: { id: string; cash: number; currency: Currency } } & SheetProps) {
  return (
    <Sheet title="Corregir el efectivo" open={open} onClose={onClose}>
      <CashForm account={account} onDone={onClose} />
    </Sheet>
  );
}

function CashForm({ account, onDone }: { account: { id: string; cash: number; currency: Currency }; onDone: () => void }) {
  const [id] = useState(newId);
  const [text, setText] = useState(toInput(account.cash));
  const value = parseAmount(text);
  const difference = value === null ? 0 : value - account.cash;
  const save = useWrite(() =>
    request<Transaction>("POST", "/transactions", {
      id, date: today(), kind: "adjustment", account_id: account.id, to_account_id: null, amount: difference, to_amount: null,
      category_id: null, description: "Ajuste del efectivo", note: "", tags: [], charges_gmf: false,
    }),
  );
  const remove = useWrite((m: Transaction) => applyBatch([m], { action: "delete" }));
  function submit(e: FormEvent) {
    e.preventDefault();
    if (value === null) return;
    if (!difference) return onDone();
    save.mutate(undefined, {
      onSuccess(m) {
        onDone();
        notify("Efectivo corregido", () => remove.mutateAsync(m).then(() => notify("Deshecho")));
      },
    });
  }
  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field
        className="large"
        label="Efectivo que muestra la plataforma"
        error={value === null ? "Ese monto no se puede leer." : undefined}
        help={difference ? `Se guarda un ajuste de ${format(difference, account.currency, true)}. No cuenta como ganancia, gasto ni ingreso.` : "Es lo que no está invertido."}
      >
        {(a) => <AmountInput {...a} value={text} onChange={setText} signed placeholder="0" />}
      </Field>
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar" />
    </form>
  );
}
