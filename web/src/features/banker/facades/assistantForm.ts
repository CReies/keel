import { useState, type FormEvent } from "react";
import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { KeyState } from "../../../api/types/banker/KeyState";
import type { ModelPrice } from "../../../api/types/banker/ModelPrice";
import type { Provider } from "../../../api/types/banker/Provider";
import { formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { navigate } from "../../../shared/lib/route.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { chatPath, parseUsd, usdInput } from "../model/banker.ts";
import { choiceOf, FREE, hostOf, isLocal, LISTENER, originOf, pricesOf, staysHome, type Choice } from "../model/setup.ts";
import { useSaveAssistant } from "./banker.ts";
import { tr } from "../../../shared/language/tr.ts";

export function useAssistantForm(s: AssistantStatus) {
  const was = s.settings;
  const first = s.models[0]!;
  const [choice, setChoice] = useState(choiceOf(s));
  const local = choice === "local";
  const provider: Provider = local ? "compatible" : choice;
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
  const [accepted, setAccepted] = useState(was !== null && !staysHome(s));
  const [submitted, setSubmitted] = useState(false);
  const save = useSaveAssistant();

  const known = s.models.filter((m) => m.provider === provider);
  function choose(next: Choice) {
    setChoice(next);
    if (next === "local") {
      setUrl(s.local[0] ?? "");
      setModel("");
      setReads(false);
      setListens(false);
      return;
    }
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
  const voiceLocal = isLocal(s, voice.url);
  /** Nothing goes out and nothing is charged. */
  const home = local && (!listens || voiceLocal);
  const price = local ? FREE : { input: parseUsd(prices.input), cached: parseUsd(prices.cached), output: parseUsd(prices.output) };
  const cap = parseUsd(limit) ?? (home ? 0 : null);
  const voicePrice = voiceLocal ? 0 : parseUsd(voice.price);
  const errors = {
    url: url.trim() ? undefined : tr("Escribe la dirección del servicio."),
    model: model.trim() ? undefined : tr("Escribe el nombre del modelo."),
    key: local || key.trim() || keyState === "saved" ? undefined : tr("Pega la clave."),
    voiceKey: !listens || sameService || voiceLocal || voiceKey.trim() || voiceState === "saved" ? undefined : tr("Pega una clave de {hostOf}.", { hostOf: hostOf(voice.url) }),
    limit: cap === null ? tr("Escribe un monto en dólares, como 5.") : undefined,
    prices: Object.values(price).includes(null) || (listens && voicePrice === null) ? tr("Escribe los precios en dólares, como {example}.", { example: formatDecimal("0.10") }) : undefined,
    accepted: accepted || home ? undefined : tr("Hace falta tu permiso para usarlo."),
  };
  const shown = submitted ? errors : ({} as Partial<typeof errors>);

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    save.mutate(
      {
        provider, url, model, reads_images: reads, accepted: accepted || home,
        ...(key.trim() && { key: key.trim() }),
        price: price as ModelPrice,
        voice: listens ? { url: voice.url, model: voice.model, price: voicePrice!, ...(voiceKey.trim() && { key: voiceKey.trim() }) } : null,
        monthly_limit: cap!,
        keep_days: keep ? Number(keep) : null,
      },
      {
        onSuccess() {
          notify(tr("Banker configurado"));
          if (!was) navigate(chatPath());
          setKey("");
          setVoiceKey("");
        },
      },
    );
  }
  return {
    choice, local, home, voiceLocal, url, setUrl, model, key, setKey,
    reads, setReads, prices, setPrices, listens, setListens,
    voice, setVoice, voiceKey, setVoiceKey, limit, setLimit,
    keep, setKeep, accepted, setAccepted, save, known,
    choose, chooseModel, keyState, voiceState, sameService, shown,
    onSubmit,
  };
}
