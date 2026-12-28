import { Field } from "../../../shared/ui/blocks/Field.tsx";

type Prices = { input: string; cached: string; output: string };
type Voice = { url: string; model: string; price: string };
type VoiceProps = { voice: Voice; onVoice: (value: Voice) => void; error?: string | undefined; free?: boolean };
type Props = VoiceProps & {
  prices: Prices;
  listens: boolean;
  onPrices: (value: Prices) => void;
};

/** Who turns the voice into text. In this network it costs nothing. */
export function VoiceFields({ voice, onVoice, error, free = false }: VoiceProps) {
  return (
    <>
      <Field label="Servicio de voz">
        {(a) => <input {...a} type="url" value={voice.url} list="services" autoComplete="off" onChange={(e) => onVoice({ ...voice, url: e.target.value })} />}
      </Field>
      <div className="pair">
        <Field label="Modelo de voz">
          {(a) => <input {...a} value={voice.model} maxLength={100} autoComplete="off" onChange={(e) => onVoice({ ...voice, model: e.target.value })} />}
        </Field>
        {!free && (
          <Field label="Dólares por minuto">
            {(a) => <input {...a} value={voice.price} inputMode="decimal" autoComplete="off" onChange={(e) => onVoice({ ...voice, price: e.target.value })} />}
          </Field>
        )}
      </div>
      {error && <p className="error">{error}</p>}
    </>
  );
}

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
      {listens && <VoiceFields voice={voice} onVoice={onVoice} />}
      {error && <p className="error">{error}</p>}
    </details>
  );
}
