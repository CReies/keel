import { useState, type FormEvent } from "react";
import type { CardInput } from "../../../api/types/cards/CardInput";
import type { CardSettings } from "../../../api/types/cards/CardSettings";
import type { Currency } from "../../../api/types/shared/Currency";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import type { RateKind } from "../model/cards.ts";
import { draftOfSettings, KINDS, settingsErrors, settingsOf, type EditableRate, type SettingsDraft } from "../model/settings.ts";
import { BankRulesFields } from "./BankRulesFields.tsx";
import { Rates } from "./Rates.tsx";
import { currencyName } from "../../../shared/lib/money/currencies.ts";
import { tr } from "../../../shared/language/tr.ts";

type Props = { currency: Currency; settings: CardSettings | null; pending: boolean; error: unknown; onSubmit: (d: Omit<CardInput, "version">) => void };

export function SettingsForm({ currency, settings, pending, error, onSubmit }: Props) {
  const [draft, setDraft] = useState(() => draftOfSettings(settings));
  const [submitted, setSubmitted] = useState(false);
  const change = (c: Partial<SettingsDraft>) => setDraft((d) => ({ ...d, ...c }));
  const setRates = (k: RateKind, l: EditableRate[]) => change({ rates: { ...draft.rates, [k]: l } });
  const errors = settingsErrors(draft);
  const show = (e: string | undefined) => (submitted ? e : undefined);

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) {
      const form = e.currentTarget;
      requestAnimationFrame(() => form.querySelector<HTMLElement>("[aria-invalid]")?.focus());
      return;
    }
    onSubmit(settingsOf(draft));
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={tr("Cupo en {currency}", { currency: currencyName(currency) })} error={show(errors.limit)}>
        {(a) => <AmountInput {...a} currency={currency} value={draft.limit} onChange={(limit) => change({ limit })} placeholder="0" />}
      </Field>
      <div className="pair">
        <Field label={tr("Últimos 4 dígitos")} error={show(errors.last4)}>
          {(a) => <input {...a} value={draft.last4} inputMode="numeric" maxLength={4} autoComplete="off" onChange={(e) => change({ last4: e.target.value.replace(/\D/g, "") })} />}
        </Field>
        <Field label={tr("Día de corte")} error={show(errors.cutoff)}>
          {(a) => <input {...a} value={draft.cutoff} inputMode="numeric" maxLength={2} autoComplete="off" onChange={(e) => change({ cutoff: e.target.value })} />}
        </Field>
      </div>
      <div className="pair">
        <Field label={tr("El pago vence")}>
          {(a) => (
            <select {...a} value={draft.rule} onChange={(e) => change({ rule: e.target.value as typeof draft.rule })}>
              <option value="day_of_month">{tr("Un día fijo del mes")}</option>
              <option value="days_after">{tr("Días después del corte")}</option>
            </select>
          )}
        </Field>
        <Field label={draft.rule === "day_of_month" ? tr("Día de pago") : tr("Cuántos días")} error={show(errors.payment)}>
          {(a) => <input {...a} value={draft.payment} inputMode="numeric" maxLength={2} autoComplete="off" onChange={(e) => change({ payment: e.target.value })} />}
        </Field>
      </div>
      <Field label={tr("Cuota de manejo mensual")} help={tr("Vacía si no cobra.")} error={show(errors.fee)}>
        {(a) => <AmountInput {...a} currency={currency} value={draft.fee} onChange={(fee) => change({ fee })} placeholder="0" />}
      </Field>
      {KINDS.slice(0, 2).map((k) => (
        <Rates key={k} kind={k} list={draft.rates[k]} submitted={submitted} onChange={(l) => setRates(k, l)} />
      ))}
      <BankRulesFields draft={draft} submitted={submitted} error={show(errors.alternative)} onChange={change} />
      <SheetFoot error={error} pending={pending} label={tr("Guardar tarjeta")} />
    </form>
  );
}
