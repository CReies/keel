import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { ModelPrice } from "../../../api/types/banker/ModelPrice";
import type { Provider } from "../../../api/types/banker/Provider";
import { usdInput } from "./banker.ts";
import { tr } from "../../../shared/language/tr.ts";

/** For the server, one of the network is like any other compatible one: it knows it by its address. */
export type Choice = Provider | "local";

export const CHOICE_NAME: Record<Choice, string> = { openai: "OpenAI", anthropic: tr("Anthropic"), compatible: tr("Otro compatible con OpenAI"), local: tr("Modelo local") };
export const LISTENER = { url: "https://api.openai.com/v1", model: "gpt-transcribe", price: 4_500 };
export const FREE: ModelPrice = { input: 0, cached: 0, output: 0 };

export const originOf = (url: string) => {
  try {
    return new URL(url).origin;
  } catch {
    return "";
  }
};
export const hostOf = (url: string) => originOf(url).replace(/^https?:\/\//, "") || tr("tu proveedor");
export const pricesOf = (p: ModelPrice) => ({ input: usdInput(p.input), cached: usdInput(p.cached), output: usdInput(p.output) });

/** Whether an address is of the network of this Keel. */
export const isLocal = (s: AssistantStatus, url: string) => s.local.some((l) => originOf(l) === originOf(url));

export function choiceOf(s: AssistantStatus): Choice {
  const was = s.settings;
  if (!was) return s.models[0]!.provider;
  return was.provider === "compatible" && isLocal(s, was.url) ? "local" : was.provider;
}

/** What is written and said to it does not leave the network. */
export const staysHome = (s: AssistantStatus) => {
  const was = s.settings;
  return was !== null && isLocal(s, was.url) && (!was.voice || isLocal(s, was.voice.url));
};
