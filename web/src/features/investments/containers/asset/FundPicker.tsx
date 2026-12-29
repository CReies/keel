import { useState } from "react";
import { useDebounced } from "../../../../shared/lib/debounce.ts";
import { formatDecimal } from "../../../../shared/lib/money/decimal.ts";
import { messageOf } from "../../../../shared/lib/errors.ts";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { useFunds } from "../../facades/investments.ts";
import { signOf } from "../../../../shared/lib/money/currencies.ts";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

const tidy = (name: string) => name.replace(/^FONDO DE INVERSI[OÓ]N COLECTIVA( ABIERTO| CERRADO)?( CON PACTO DE PERMANENCIA)?( DENOMINADO)? /i, "");

/** The participation is recognized by the value of its unit, which the platform also shows. */
export function FundPicker({ value, onChange, onName }: { value: string; onChange: (code: string) => void; onName: (name: string) => void }) {
  const [text, setText] = useState("");
  const settled = useDebounced(text.trim(), 300);
  const q = useFunds(settled);
  const searching = settled.length > 2;
  const list = searching ? (q.data ?? []) : [];
  return (
    <>
      <Field label={tr("Buscar el fondo")} help={tr("Con el nombre o la entidad. Su valor se actualiza solo desde datos públicos.")}>
        {(a) => <input {...a} type="search" value={text} autoComplete="off" placeholder={tr("acciones")} onChange={(e) => setText(e.target.value)} />}
      </Field>
      <div aria-live="polite" aria-atomic="true">
        {searching && q.isFetching && <p className="muted">{tr("Buscando…")}</p>}
        {searching && q.isError && <p className="error">{messageOf(q.error)}</p>}
        {searching && q.isSuccess && !q.isFetching && !list.length && <p className="muted">{tr("Ningún fondo coincide. Puedes escribir su precio a mano.")}</p>}
      </div>
      {list.length > 0 && (
        <fieldset className="funds">
          <legend className="sr-only">{tr("Participación")}</legend>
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
                  {rich("{entity}. Participación {share}, unidad a {price} el {date}", { entity: f.entity, share: f.participation, price: `${signOf("COP")}\u00a0${formatDecimal(f.price)}`, date: <Day date={f.date} /> })}
                </span>
              </span>
            </label>
          ))}
        </fieldset>
      )}
      {value && (
        <button type="button" className="button quiet" onClick={() => onChange("")}>
          {tr("Mejor escribir el precio a mano")}
        </button>
      )}
    </>
  );
}
