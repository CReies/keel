import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { ProposalStatus } from "../../../api/types/banker/ProposalStatus";
import { separators } from "../../../shared/lib/region.ts";
import { localNumber } from "../../../shared/lib/money/money.ts";
import { tr } from "../../../shared/language/tr.ts";

export const chatPath = (id?: string) => (id ? `/banker?c=${id}` : "/banker");

/** Millionths of a dollar, as the user reads them. */
export const usd = (micros: number) => (micros > 0 && micros < 10_000 ? tr("menos de {number} USD", { number: localNumber(0.01, 2) }) : `${localNumber(micros / 1e6, 2, 2)} USD`);

/** What is typed, in millionths of a dollar. `null` if it is not an amount. */
export function parseUsd(text: string): number | null {
  const m = /^(\d{1,6})(?:[.,](\d{0,6}))?$/.exec(text.trim());
  return m ? Number(m[1]! + (m[2] ?? "").padEnd(6, "0")) : null;
}
export const usdInput = (micros: number) => {
  const cents = String(micros % 1e6).padStart(6, "0").replace(/0+$/, "");
  return `${Math.trunc(micros / 1e6)}${cents && separators()[1] + cents.padEnd(2, "0")}`;
};

export const STATUS_NAME: Record<Exclude<ProposalStatus, "open">, string> = {
  confirmed: tr("Guardado"),
  cancelled: tr("Cancelado"),
  replaced: tr("Corregido más abajo"),
  expired: tr("Venció sin confirmar"),
  undone: tr("Eliminado"),
};

/** `0:07` */
export const clock = (seconds: number) => `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;

/** Why it cannot be used now, if it cannot. */
export const blockOf = (s: AssistantStatus) => (!s.settings ? "off" : !s.ready ? "key" : s.stopped ? "limit" : null);

/** The recording and photos sent from here, to try again without choosing them again. */
export const sentFiles = new Map<string, Attached>();
export type Attached = { photos: Blob[]; voice?: Blob; seconds?: number };

export function formOf(id: string, text: string, files: Attached): FormData {
  const f = new FormData();
  f.set("id", id);
  f.set("text", text);
  files.photos.forEach((p) => f.append("photo", p, "photo.jpg"));
  if (files.voice) f.set("voice", files.voice, "voice");
  if (files.seconds) f.set("seconds", String(files.seconds));
  return f;
}
