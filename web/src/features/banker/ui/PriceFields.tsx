import { Field } from "../../../shared/ui/blocks/Field.tsx";

type Prices = { input: string; cached: string; output: string };
type Voice = { url: string; model: string; price: string };
type Props = {
  prices: Prices;
  voice: Voice;
  listens: boolean;
  error: string | undefined;
  onPrices: (value: Prices) => void;
  onVoice: (value: Voice) => void;
};

export function PriceFields({ prices, voice, listens, error, onPrices, onVoice }: Props) {
  return (
    <details open={Boolean(error)}>
      <summary>Precios y voz</summary>
      <p className="muted">Sirven para calcular el gasto del mes. Cambian si tu proveedor los cambia.</p>
      <fieldset className="prices">
        <legend className="muted">Dólares por millón de tokens</legend>
        {(["input", "cached", "output"] as const).map((k) => (
          <Field key={k} label={{ input: "Entrada", cached: "Entrada repetida", output: "Respuesta" }[k]}>
            {(a) => <input {...a} value={prices[k]} inputMode="decimal" autoComplete="off" onChange={(e) => onPrices({ ...prices, [k]: e.target.value })} />}
          </Field>
        ))}
      </fieldset>
      {listens && (
        <>
          <Field label="Servicio de voz">
            {(a) => <input {...a} type="url" value={voice.url} list="services" autoComplete="off" onChange={(e) => onVoice({ ...voice, url: e.target.value })} />}
          </Field>
          <div className="pair">
            <Field label="Modelo de voz">
              {(a) => <input {...a} value={voice.model} maxLength={100} autoComplete="off" onChange={(e) => onVoice({ ...voice, model: e.target.value })} />}
            </Field>
            <Field label="Dólares por minuto">
              {(a) => <input {...a} value={voice.price} inputMode="decimal" autoComplete="off" onChange={(e) => onVoice({ ...voice, price: e.target.value })} />}
            </Field>
          </div>
        </>
      )}
      {error && <p className="error">{error}</p>}
    </details>
  );
}
