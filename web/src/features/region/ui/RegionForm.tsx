import { useState, type FormEvent } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import type { NumberStyle } from "../../../api/types/region/NumberStyle";
import type { Region } from "../../../api/types/region/Region";
import type { RegionOptions } from "../../../api/types/region/RegionOptions";
import { fullName, optionName } from "../../../shared/lib/money/currencies.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { countryName, draftOf, errorsOf, NUMBERS, regionOf, withCountry, zoneName, type RegionDraft } from "../model/region.ts";
import { tr } from "../../../shared/language/tr.ts";
import { locale } from "../../../shared/language/current.ts";

type Props = { region: Region; options: RegionOptions; pending: boolean; error: unknown; onSubmit: (r: Region) => void };

export function RegionForm({ region, options, pending, error, onSubmit }: Props) {
  const [draft, setDraft] = useState(() => draftOf(region));
  const [submitted, setSubmitted] = useState(false);
  const change = (c: Partial<RegionDraft>) => setDraft((d) => ({ ...d, ...c }));
  const errors = errorsOf(draft);
  const country = options.countries.find((c) => c.region.country === draft.country);
  const countries = options.countries.map((c) => c.region.country!).sort((a, b) => countryName(a).localeCompare(countryName(b), locale));

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!errors.name && !errors.percent) onSubmit(regionOf(draft));
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={tr("País")} help={tr("Pone lo demás. Puedes cambiar cada cosa.")}>
        {(a) => (
          <select {...a} value={draft.country ?? ""} onChange={(e) => setDraft(withCountry(draft, e.target.value || null, options.countries))}>
            {countries.map((c) => (
              <option key={c} value={c}>
                {countryName(c)}
              </option>
            ))}
            <option value="">{tr("Otro")}</option>
          </select>
        )}
      </Field>
      <Field label={tr("Moneda principal")} help={tr("En ella se suman tus totales. Tus movimientos no cambian.")}>
        {(a) => (
          <select {...a} value={draft.currency} onChange={(e) => change({ currency: e.target.value as Currency })}>
            {[...options.currencies]
              .sort((x, y) => fullName(x).localeCompare(fullName(y), locale))
              .map((c) => (
                <option key={c} value={c}>
                  {optionName(c)}
                </option>
              ))}
          </select>
        )}
      </Field>
      <Field label={tr("Zona horaria")}>{(a) => <ZoneSelect {...a} value={draft.zone} own={country?.zones ?? []} onChange={(zone) => change({ zone })} />}</Field>
      <Field label={tr("Números")}>
        {(a) => (
          <select {...a} value={draft.numbers} onChange={(e) => change({ numbers: e.target.value as NumberStyle })}>
            {NUMBERS.map(([k, sample]) => (
              <option key={k} value={k}>
                {sample}
              </option>
            ))}
          </select>
        )}
      </Field>
      <label className="check">
        <input type="checkbox" checked={draft.taxed} onChange={(e) => change({ taxed: e.target.checked })} />
        {tr("Impuesto por transacción")}
      </label>
      {draft.taxed && (
        <>
          <div className="pair">
            <Field label={tr("Nombre")} error={submitted ? errors.name : undefined}>
              {(a) => <input {...a} value={draft.taxName} maxLength={60} autoComplete="off" onChange={(e) => change({ taxName: e.target.value })} />}
            </Field>
            <Field label={tr("Porcentaje")} error={submitted ? errors.percent : undefined}>
              {(a) => <input {...a} value={draft.percent} inputMode="decimal" autoComplete="off" onChange={(e) => change({ percent: e.target.value })} />}
            </Field>
          </div>
          <p className="help">{tr("Se cobra en las cuentas en {currency}. Cambiarlo no toca lo ya registrado.", { currency: fullName(country?.region.currency ?? draft.currency) })}</p>
        </>
      )}
      <SheetFoot error={error} pending={pending} label={tr("Guardar")} />
    </form>
  );
}

type ZoneProps = { id: string; value: string; own: string[]; onChange: (zone: string) => void };

/** Those of the country first. Whoever lives elsewhere also finds theirs. */
function ZoneSelect({ value, own, onChange, ...a }: ZoneProps) {
  const [all] = useState(() => Intl.supportedValuesOf("timeZone"));
  const rest = [...new Set([...all, "Etc/UTC", ...(own.includes(value) ? [] : [value])])].filter((z) => !own.includes(z));
  const list = (zones: string[]) =>
    zones.map((z) => (
      <option key={z} value={z}>
        {zoneName(z)}
      </option>
    ));
  return (
    <select {...a} value={value} onChange={(e) => onChange(e.target.value)}>
      {own.length > 0 && <optgroup label={tr("En tu país")}>{list(own)}</optgroup>}
      <optgroup label={tr("En el mundo")}>{list(rest.sort((x, y) => zoneName(x).localeCompare(zoneName(y), locale)))}</optgroup>
    </select>
  );
}
