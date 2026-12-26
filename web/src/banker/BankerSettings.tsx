import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useSession } from "../features/session/facades/session.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { AssistantInput } from "../api/types/AssistantInput";
import type { AssistantStatus } from "../api/types/AssistantStatus";
import type { KeyState } from "../api/types/KeyState";
import type { ModelPrice } from "../api/types/ModelPrice";
import type { Provider } from "../api/types/Provider";
import { Link } from "../shared/ui/elements/Link.tsx";
import { navigate } from "../shared/lib/route.ts";
import { notify } from "../shared/lib/toasts.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { Discord } from "./Discord.tsx";
import { chatPath, parseUsd, usd, usdInput } from "./model.ts";
import { useAssistant } from "./queries.ts";

const PROVIDER_NAME: Record<Provider, string> = { openai: "OpenAI", anthropic: "Anthropic", compatible: "Otro compatible con OpenAI" };
const LISTENER = { url: "https://api.openai.com/v1", model: "gpt-transcribe", price: 4_500 };
const KEEP = [
  ["", "Siempre"],
  ["365", "Un año"],
  ["90", "90 días"],
  ["30", "30 días"],
] as const;

export function BankerSettings() {
  const q = useAssistant();
  const admin = useSession().data?.user?.admin;
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return (
    <>
      {q.data.settings ? (
        <section>
          <p className="muted">
            Este mes: {usd(q.data.spent)} de {usd(q.data.settings.monthly_limit)}. Es un cálculo de Keel; el cobro real lo ves en tu proveedor.
          </p>
          {q.data.ready && (
            <Link className="button" href={chatPath()}>
              Abrir el chat
            </Link>
          )}
        </section>
      ) : (
        <p className="muted">El asistente que registra lo que le cuentas y responde sobre tus finanzas. Funciona con tu propia clave, y solo tú la usas.</p>
      )}
      <Form s={q.data} />
      {/* The bot is of everyone: the administrator sets it up even without using it. */}
      {(q.data.settings || admin) && <Discord admin={admin ?? false} />}
    </>
  );
}

const originOf = (url: string) => {
  try {
    return new URL(url).origin;
  } catch {
    return "";
  }
};
const hostOf = (url: string) => originOf(url).replace(/^https?:\/\//, "") || "tu proveedor";
const pricesOf = (p: ModelPrice) => ({ input: usdInput(p.input), cached: usdInput(p.cached), output: usdInput(p.output) });

function Form({ s }: { s: AssistantStatus }) {
  const was = s.settings;
  const first = s.models[0]!;
  const [provider, setProvider] = useState<Provider>(was?.provider ?? first.provider);
  const [url, setUrl] = useState(was?.url ?? first.url);
  const [model, setModel] = useState(was?.model ?? first.model);
  const [key, setKey] = useState("");
  const [reads, setReads] = useState(was?.reads_images ?? true);
  const [prices, setPrices] = useState(pricesOf(was?.price ?? first.price));
  const [listens, setListens] = useState(was ? was.voice !== null : true);
  const [voice, setVoice] = useState({ url: was?.voice?.url ?? LISTENER.url, model: was?.voice?.model ?? LISTENER.model, price: usdInput(was?.voice?.price ?? LISTENER.price) });
  const [voiceKey, setVoiceKey] = useState("");
  const [limit, setLimit] = useState(usdInput(was?.monthly_limit ?? 5_000_000));
  const [keep, setKeep] = useState(String(was?.keep_days ?? ""));
  const [accepted, setAccepted] = useState(was !== null);
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: AssistantInput) => request<AssistantStatus>("PUT", "/assistant", d));

  const known = s.models.filter((m) => m.provider === provider);
  function choose(next: Provider) {
    setProvider(next);
    const m = s.models.find((x) => x.provider === next);
    if (!m) return setUrl("");
    setUrl(m.url);
    chooseModel(m.model);
  }
  function chooseModel(name: string) {
    setModel(name);
    const m = s.models.find((x) => x.model === name);
    if (m) setPrices(pricesOf(m.price));
  }

  const kept = (state: KeyState | undefined, before: string | undefined, now: string) => (before && originOf(before) === originOf(now) ? (state ?? "missing") : "missing");
  const keyState = kept(was?.key, was?.url, url);
  const voiceState = kept(was?.voice?.key, was?.voice?.url, voice.url);
  const sameService = originOf(voice.url) === originOf(url);
  const price = { input: parseUsd(prices.input), cached: parseUsd(prices.cached), output: parseUsd(prices.output) };
  const cap = parseUsd(limit);
  const voicePrice = parseUsd(voice.price);
  const errors = {
    url: url.trim() ? undefined : "Escribe la dirección del servicio.",
    model: model.trim() ? undefined : "Escribe el nombre del modelo.",
    key: key.trim() || keyState === "saved" ? undefined : "Pega la clave.",
    voiceKey: !listens || sameService || voiceKey.trim() || voiceState === "saved" ? undefined : `Pega una clave de ${hostOf(voice.url)}.`,
    limit: cap === null ? "Escribe un monto en dólares, como 5." : undefined,
    prices: Object.values(price).includes(null) || (listens && voicePrice === null) ? "Escribe los precios en dólares, como 0,10." : undefined,
    accepted: accepted ? undefined : "Hace falta tu permiso para usarlo.",
  };
  const shown = submitted ? errors : ({} as Partial<typeof errors>);

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    save.mutate(
      {
        provider, url, model, reads_images: reads, accepted,
        ...(key.trim() && { key: key.trim() }),
        price: price as ModelPrice,
        voice: listens ? { url: voice.url, model: voice.model, price: voicePrice!, ...(voiceKey.trim() && { key: voiceKey.trim() }) } : null,
        monthly_limit: cap!,
        keep_days: keep ? Number(keep) : null,
      },
      {
        onSuccess() {
          notify("Banker configurado");
          if (!was) navigate(chatPath());
          setKey("");
          setVoiceKey("");
        },
      },
    );
  }
  const saved = (state: KeyState) =>
    state === "saved" ? "Ya hay una guardada. Escribe otra solo para cambiarla." : state === "unreadable" ? "La clave se guardó en otra instalación: escríbela de nuevo." : undefined;
  const secret = { type: "password", autoComplete: "off", spellCheck: false, maxLength: 500 } as const;
  return (
    <form className="form banker-settings" onSubmit={onSubmit} noValidate>
      <Field label="Proveedor">
        {(a) => (
          <select {...a} value={provider} onChange={(e) => choose(e.target.value as Provider)}>
            {(Object.keys(PROVIDER_NAME) as Provider[]).map((p) => (
              <option key={p} value={p}>
                {PROVIDER_NAME[p]}
              </option>
            ))}
          </select>
        )}
      </Field>
      {provider === "compatible" && (
        <Field label="Dirección del servicio" error={shown.url} help="Solo se admiten los proveedores de la lista. Quien administra Keel puede agregar otros.">
          {(a) => <input {...a} type="url" value={url} list="services" placeholder="https://" autoComplete="off" onChange={(e) => setUrl(e.target.value)} />}
        </Field>
      )}
      <datalist id="services">
        {s.allowed.map((o) => (
          <option key={o} value={o} />
        ))}
      </datalist>
      <Field label="Modelo" error={shown.model}>
        {(a) => <input {...a} value={model} list="models" maxLength={100} autoComplete="off" spellCheck={false} onChange={(e) => chooseModel(e.target.value)} />}
      </Field>
      <datalist id="models">
        {known.map((m) => (
          <option key={m.model} value={m.model} />
        ))}
      </datalist>
      <Field label="Clave" error={shown.key} help={saved(keyState) ?? "La creas en la página de tu proveedor. Se guarda cifrada y no se vuelve a mostrar."}>
        {(a) => <input {...a} {...secret} value={key} onChange={(e) => setKey(e.target.value)} />}
      </Field>
      <label className="check">
        <input type="checkbox" checked={reads} onChange={(e) => setReads(e.target.checked)} />
        El modelo entiende fotos
      </label>
      <label className="check">
        <input type="checkbox" checked={listens} onChange={(e) => setListens(e.target.checked)} />
        Usar notas de voz
      </label>
      {listens && !sameService && (
        <Field label={`Clave para la voz, de ${hostOf(voice.url)}`} error={shown.voiceKey} help={saved(voiceState) ?? "Este proveedor no convierte audio en texto: eso lo hace otro servicio, con su propia clave."}>
          {(a) => <input {...a} {...secret} value={voiceKey} onChange={(e) => setVoiceKey(e.target.value)} />}
        </Field>
      )}
      <div className="pair">
        <Field label="Tope al mes, en dólares" error={shown.limit} help="Al llegar, tú decides si sigues.">
          {(a) => <input {...a} value={limit} inputMode="decimal" autoComplete="off" onChange={(e) => setLimit(e.target.value)} />}
        </Field>
        <Field label="Guardar las conversaciones">
          {(a) => (
            <select {...a} value={keep} onChange={(e) => setKeep(e.target.value)}>
              {!KEEP.some(([v]) => v === keep) && <option value={keep}>{keep} días</option>}
              {KEEP.map(([v, name]) => (
                <option key={v} value={v}>
                  {name}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      <details open={Boolean(shown.prices)}>
        <summary>Precios y voz</summary>
        <p className="muted">Sirven para calcular el gasto del mes. Cambian si tu proveedor los cambia.</p>
        <fieldset className="prices">
          <legend className="muted">Dólares por millón de tokens</legend>
          {(["input", "cached", "output"] as const).map((k) => (
            <Field key={k} label={{ input: "Entrada", cached: "Entrada repetida", output: "Respuesta" }[k]}>
              {(a) => <input {...a} value={prices[k]} inputMode="decimal" autoComplete="off" onChange={(e) => setPrices({ ...prices, [k]: e.target.value })} />}
            </Field>
          ))}
        </fieldset>
        {listens && (
          <>
            <Field label="Servicio de voz">
              {(a) => <input {...a} type="url" value={voice.url} list="services" autoComplete="off" onChange={(e) => setVoice({ ...voice, url: e.target.value })} />}
            </Field>
            <div className="pair">
              <Field label="Modelo de voz">
                {(a) => <input {...a} value={voice.model} maxLength={100} autoComplete="off" onChange={(e) => setVoice({ ...voice, model: e.target.value })} />}
              </Field>
              <Field label="Dólares por minuto">
                {(a) => <input {...a} value={voice.price} inputMode="decimal" autoComplete="off" onChange={(e) => setVoice({ ...voice, price: e.target.value })} />}
              </Field>
            </div>
          </>
        )}
        {shown.prices && <p className="error">{shown.prices}</p>}
      </details>
      <div className="field">
        <label className="check">
          <input type="checkbox" checked={accepted} onChange={(e) => setAccepted(e.target.checked)} {...(shown.accepted && { "aria-invalid": true, "aria-describedby": "e-accepted" })} />
          <span>
            Acepto que lo que le escriba, las fotos, las notas de voz y las cifras que consulte salgan de Keel hacia {hostOf(url)}
            {listens && !sameService && ` y ${hostOf(voice.url)}`}.
          </span>
        </label>
        {shown.accepted && (
          <p id="e-accepted" className="error">
            {shown.accepted}
          </p>
        )}
        <p className="help">Keel guarda las fotos en la conversación y en el movimiento que confirmes, y borra los audios apenas los lee. Oculta los números de tarjeta que escribas, pero en una foto no puede ocultarlos.</p>
      </div>
      <div className="actions">
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Guardar"}
        </button>
      </div>
      {save.isError && (
        <p className="error" role="alert">
          {messageOf(save.error)}
        </p>
      )}
    </form>
  );
}
