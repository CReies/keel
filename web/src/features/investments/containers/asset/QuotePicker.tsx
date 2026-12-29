import type { AssetQuote } from "../../../../api/types/investments/AssetQuote";
import type { Currency } from "../../../../api/types/shared/Currency";
import { signOf } from "../../../../shared/lib/money/currencies.ts";
import { formatDecimal } from "../../../../shared/lib/money/decimal.ts";
import { messageOf } from "../../../../shared/lib/errors.ts";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { Day } from "../../../../shared/ui/elements/Day.tsx";
import { usePlugins } from "../../../plugins/facades/plugins.ts";
import { useTryQuote } from "../../facades/assets.ts";
import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

type Props = { value: AssetQuote | null; currency: Currency; error: string | undefined; onChange: (q: AssetQuote | null) => void };

/** The plugin that knows the price, and how it calls what someone has. Without any, nothing is asked. */
export function QuotePicker({ value, currency, error, onChange }: Props) {
  const { data } = usePlugins();
  const probe = useTryQuote();
  const sources = (data?.installed ?? []).filter((p) => p.prices);
  const source = sources.find((p) => p.id === value?.plugin);
  if (!sources.length && !value) return null;
  const change = (next: AssetQuote | null) => {
    probe.reset();
    onChange(next);
  };
  return (
    <>
      <Field label={tr("Precio")}>
        {(a) => (
          <select {...a} value={value?.plugin ?? ""} onChange={(e) => change(e.target.value ? { plugin: e.target.value, code: value?.code ?? "" } : null)}>
            <option value="">{tr("Lo escribo yo")}</option>
            {sources.map((p) => (
              <option key={p.id} value={p.id}>
                {tr("Lo trae {name}", { name: p.name })}
              </option>
            ))}
            {value && !source && <option value={value.plugin}>{tr("Un plugin que ya no está")}</option>}
          </select>
        )}
      </Field>
      {value && (
        <Field label={tr("Código")} error={error} help={source?.prices ? tr("Como lo escribe su fuente. Por ejemplo, {example}.", { example: source.prices.example }) : undefined}>
          {(a) => <input {...a} value={value.code} maxLength={40} autoComplete="off" autoCapitalize="characters" spellCheck={false} onChange={(e) => change({ ...value, code: e.target.value })} />}
        </Field>
      )}
      {value && source && (
        <div className="actions">
          <button type="button" className="button" disabled={probe.isPending || !value.code.trim()} onClick={() => probe.mutate({ ...value, code: value.code.trim(), currency })}>
            {probe.isPending ? tr("Preguntando…") : tr("Probar el código")}
          </button>
        </div>
      )}
      <div aria-live="polite" aria-atomic="true">
        {probe.isError && <p className="error">{messageOf(probe.error)}</p>}
        {probe.data && (
          <p>
            {rich("Cada unidad vale {price} el {date}.", { price: `${signOf(currency)}\u00a0${formatDecimal(probe.data.price)}`, date: <Day date={probe.data.date} /> })}
          </p>
        )}
      </div>
    </>
  );
}
