import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { CardInput } from "../api/types/CardInput";
import type { CardSettings } from "../api/types/CardSettings";
import type { CardTerms } from "../api/types/CardTerms";
import type { CardView } from "../api/types/CardView";
import type { Currency } from "../api/types/Currency";
import { today } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { CURRENCY_NAME, parseAmount, toInput } from "../shared/lib/money.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { DEFAULT_TERMS, RATE_NAME, sortRates, type RateKind } from "./model.ts";
import { parseRate } from "../shared/lib/decimal.ts";

type Props = { id: string; currency: Currency; settings: CardSettings | null; open: boolean; onClose: () => void };

export function SettingsSheet(p: Props) {
  return (
    <Sheet title="Configurar tarjeta" open={p.open} onClose={p.onClose}>
      <EditForm {...p} />
    </Sheet>
  );
}

interface EditableRate {
  key: string;
  from: string;
  annual: string;
}
type EditableRates = Record<RateKind, EditableRate[]>;
const KINDS: RateKind[] = ["purchase", "late", "advance"];

const whole = (text: string, min: number, max: number) => {
  const n = /^\d{1,3}$/.test(text.trim()) ? Number(text) : NaN;
  return n >= min && n <= max ? n : null;
};

function EditForm({ id, currency, settings, onClose }: Props) {
  const terms = settings?.terms;
  const [limit, setLimit] = useState(settings ? toInput(settings.credit_limit) : "");
  const [last4, setLast4] = useState(settings?.last4 ?? "");
  const [cutoff, setCutoff] = useState(terms ? String(terms.cutoff_day) : "");
  const [rule, setRule] = useState<CardTerms["payment"]["rule"]>(terms?.payment.rule ?? "day_of_month");
  const [payment, setPayment] = useState(terms ? String(terms.payment.value) : "");
  const [fee, setFee] = useState(terms?.monthly_fee ? toInput(terms.monthly_fee) : "");
  const [bank, setBank] = useState(() => ({ ...DEFAULT_TERMS, ...terms }));
  const [alternative, setAlternative] = useState(terms?.alternative_percent ? String(terms.alternative_percent) : "");
  const [rates, setRates] = useState<EditableRates>(() => {
    const of = (k: RateKind) => sortRates(settings?.rates[k] ?? []).map((r) => ({ key: newId(), from: r.from, annual: r.annual.replace(".", ",") }));
    return { purchase: of("purchase"), advance: of("advance"), late: of("late") };
  });
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: CardInput) => request<CardView>("PUT", `/cards/${id}`, d));

  const values = {
    limit: parseAmount(limit),
    cutoff: whole(cutoff, 1, 31),
    payment: rule === "day_of_month" ? whole(payment, 1, 31) : whole(payment, 1, 60),
    alternative: alternative ? whole(alternative, 1, 100) : null,
  };
  const errors = {
    limit: values.limit === null ? "Escribe el cupo." : undefined,
    last4: /^(\d{4})?$/.test(last4) ? undefined : "Solo los últimos 4 dígitos.",
    cutoff: values.cutoff === null ? "Un día entre 1 y 31." : undefined,
    payment: values.payment === null ? (rule === "day_of_month" ? "Un día entre 1 y 31." : "Entre 1 y 60 días.") : undefined,
    alternative: alternative && values.alternative === null ? "Entre 1 y 100." : undefined,
    rates: KINDS.some((k) => rates[k].some((r) => parseRate(r.annual) === null)) || undefined,
  };
  const show = (e: string | undefined) => (submitted ? e : undefined);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) {
      const form = e.currentTarget;
      requestAnimationFrame(() => form.querySelector<HTMLElement>("[aria-invalid]")?.focus());
      return;
    }
    const dated = (k: RateKind) => sortRates(rates[k].map((r) => ({ from: r.from, annual: parseRate(r.annual)! })));
    save.mutate(
      {
        version: settings?.version ?? 0,
        credit_limit: values.limit!,
        last4,
        terms: { ...bank, cutoff_day: values.cutoff!, payment: { rule, value: values.payment! }, monthly_fee: parseAmount(fee) ?? 0, alternative_percent: values.alternative },
        rates: { purchase: dated("purchase"), advance: dated("advance"), late: dated("late") },
      },
      {
        onSuccess() {
          onClose();
          notify("Tarjeta guardada");
        },
      },
    );
  }

  const toggle = (k: "includes_cutoff_day" | "defers_first_interest" | "charges_payment_day" | "truncates_installments", text: string) => (
    <label className="check">
      <input type="checkbox" checked={bank[k]} onChange={(e) => setBank({ ...bank, [k]: e.target.checked })} />
      {text}
    </label>
  );

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={`Cupo en ${CURRENCY_NAME[currency].toLowerCase()}`} error={show(errors.limit)}>
        {(a) => <AmountInput {...a} value={limit} onChange={setLimit} placeholder="0" />}
      </Field>
      <div className="pair">
        <Field label="Últimos 4 dígitos" error={show(errors.last4)}>
          {(a) => <input {...a} value={last4} inputMode="numeric" maxLength={4} autoComplete="off" onChange={(e) => setLast4(e.target.value.replace(/\D/g, ""))} />}
        </Field>
        <Field label="Día de corte" error={show(errors.cutoff)}>
          {(a) => <input {...a} value={cutoff} inputMode="numeric" maxLength={2} autoComplete="off" onChange={(e) => setCutoff(e.target.value)} />}
        </Field>
      </div>
      <div className="pair">
        <Field label="El pago vence">
          {(a) => (
            <select {...a} value={rule} onChange={(e) => setRule(e.target.value as typeof rule)}>
              <option value="day_of_month">Un día fijo del mes</option>
              <option value="days_after">Días después del corte</option>
            </select>
          )}
        </Field>
        <Field label={rule === "day_of_month" ? "Día de pago" : "Cuántos días"} error={show(errors.payment)}>
          {(a) => <input {...a} value={payment} inputMode="numeric" maxLength={2} autoComplete="off" onChange={(e) => setPayment(e.target.value)} />}
        </Field>
      </div>
      <Field label="Cuota de manejo mensual" help="Vacía si no cobra.">
        {(a) => <AmountInput {...a} value={fee} onChange={setFee} placeholder="0" />}
      </Field>
      {KINDS.slice(0, 2).map((k) => (
        <Rates key={k} kind={k} list={rates[k]} submitted={submitted} onChange={(l) => setRates({ ...rates, [k]: l })} />
      ))}
      <details>
        <summary>Reglas del banco</summary>
        <div className="form">
          <Rates kind="advance" list={rates.advance} submitted={submitted} onChange={(l) => setRates({ ...rates, advance: l })} />
          <Field label="Los intereses se cobran">
            {(a) => (
              <select {...a} value={bank.interest_method} onChange={(e) => setBank({ ...bank, interest_method: e.target.value as CardTerms["interest_method"] })}>
                <option value="monthly">Por mes completo</option>
                <option value="daily">Por cada día</option>
              </select>
            )}
          </Field>
          <Field label="Lo que pagues de más abona a">
            {(a) => (
              <select {...a} value={bank.excess} onChange={(e) => setBank({ ...bank, excess: e.target.value as CardTerms["excess"] })}>
                <option value="last_installments">Las últimas cuotas</option>
                <option value="oldest_purchase">La compra más antigua</option>
              </select>
            )}
          </Field>
          <Field label="Pago alternativo, % del mínimo" help="Lo que basta para no quedar en mora, si el banco lo ofrece." error={show(errors.alternative)}>
            {(a) => <input {...a} value={alternative} inputMode="numeric" maxLength={3} autoComplete="off" onChange={(e) => setAlternative(e.target.value)} />}
          </Field>
          <div>
            {toggle("includes_cutoff_day", "Lo comprado el día del corte entra en ese corte")}
            {toggle("defers_first_interest", "El primer interés se cobra en el segundo corte")}
            {toggle("charges_payment_day", "El día del pago también cobra interés")}
            {toggle("truncates_installments", "Las cuotas se cortan al centavo, sin redondear")}
          </div>
        </div>
      </details>
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Guardar tarjeta"}
        </button>
      </footer>
    </form>
  );
}

/** Each rate applies from its date on. A purchase keeps the one of its day. */
function Rates({ kind, list, submitted, onChange }: { kind: RateKind; list: EditableRate[]; submitted: boolean; onChange: (l: EditableRate[]) => void }) {
  const name = RATE_NAME[kind];
  const update = (key: string, c: Partial<EditableRate>) => onChange(list.map((r) => (r.key === key ? { ...r, ...c } : r)));
  return (
    <fieldset className="splits">
      <legend>{name}, % efectivo anual</legend>
      {list.map((r, i) => {
        const wrong = submitted && parseRate(r.annual) === null;
        return (
          <div key={r.key}>
            <div className="split rate">
              <input
                aria-label={`${name} ${i + 1}`}
                {...(wrong && { "aria-invalid": true as const, "aria-describedby": `${r.key}-e` })}
                value={r.annual}
                inputMode="decimal"
                placeholder="25,5"
                autoComplete="off"
                onChange={(e) => update(r.key, { annual: e.target.value })}
              />
              <input aria-label={`${name} ${i + 1}, desde`} type="date" value={r.from} onChange={(e) => e.target.value && update(r.key, { from: e.target.value })} />
              <button type="button" className="button quiet" aria-label={`Quitar ${name.toLowerCase()} ${i + 1}`} onClick={() => onChange(list.filter((x) => x !== r))}>
                Quitar
              </button>
            </div>
            {wrong && (
              <p id={`${r.key}-e`} className="error">
                Escribe un porcentaje, como 25,5.
              </p>
            )}
          </div>
        );
      })}
      {kind === "advance" && !list.length && <p className="help">Sin una propia se usa la de compras.</p>}
      <button
        type="button"
        className="button"
        // The first one covers the purchases already recorded.
        onClick={() => onChange([...list, { key: newId(), from: list.length ? today() : "2000-01-01", annual: "" }])}
      >
        {list.length ? "Agregar un cambio de tasa" : `Agregar ${name.toLowerCase()}`}
      </button>
    </fieldset>
  );
}
