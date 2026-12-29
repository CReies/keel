import { today } from "../../../shared/lib/dates.ts";
import { parseRate, formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { newId } from "../../../shared/lib/id.ts";
import { RATE_NAME, type RateKind } from "../model/cards.ts";
import type { EditableRate } from "../model/settings.ts";
import { tr } from "../../../shared/language/tr.ts";

type Props = { kind: RateKind; list: EditableRate[]; submitted: boolean; onChange: (l: EditableRate[]) => void };

/** Each rate applies from its date on. A purchase keeps the one of its day. */
export function Rates({ kind, list, submitted, onChange }: Props) {
  const name = RATE_NAME[kind];
  return (
    <fieldset className="splits">
      <legend>{tr("{name}, % efectivo anual", { name })}</legend>
      {list.map((r, i) => (
        <RateRow
          key={r.key}
          name={name}
          place={i + 1}
          rate={r}
          wrong={submitted && parseRate(r.annual) === null}
          onChange={(c) => onChange(list.map((x) => (x.key === r.key ? { ...x, ...c } : x)))}
          onRemove={() => onChange(list.filter((x) => x !== r))}
        />
      ))}
      {kind === "advance" && !list.length && <p className="help">{tr("Sin una propia se usa la de compras.")}</p>}
      <button
        type="button"
        className="button"
        // The first one covers the purchases already recorded.
        onClick={() => onChange([...list, { key: newId(), from: list.length ? today() : "2000-01-01", annual: "" }])}
      >
        {list.length ? tr("Agregar un cambio de tasa") : tr("Agregar {name}", { name: name.toLowerCase() })}
      </button>
    </fieldset>
  );
}

type RowProps = { name: string; place: number; rate: EditableRate; wrong: boolean; onChange: (c: Partial<EditableRate>) => void; onRemove: () => void };

const RateRow = ({ name, place, rate: r, wrong, onChange, onRemove }: RowProps) => (
  <div>
    <div className="split rate">
      <input
        aria-label={`${name} ${place}`}
        {...(wrong && { "aria-invalid": true as const, "aria-describedby": `${r.key}-e` })}
        value={r.annual}
        inputMode="decimal"
        placeholder={formatDecimal("25.5")}
        autoComplete="off"
        onChange={(e) => onChange({ annual: e.target.value })}
      />
      <input aria-label={`${name} ${place}, desde`} type="date" value={r.from} onChange={(e) => e.target.value && onChange({ from: e.target.value })} />
      <button type="button" className="button quiet" aria-label={tr("Quitar {name} {place}", { name: name.toLowerCase(), place })} onClick={onRemove}>
        {tr("Quitar")}
      </button>
    </div>
    {wrong && (
      <p id={`${r.key}-e`} className="error">
        {tr("Escribe un porcentaje, como {number}.", { number: formatDecimal("25.5") })}
      </p>
    )}
  </div>
);
