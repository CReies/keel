import type { OfferedPlugin } from "../../../api/types/plugins/OfferedPlugin";
import type { Plugin } from "../../../api/types/plugins/Plugin";
import { listed } from "../../../shared/language/listed.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What is installed, with the one that would replace it if there is a newer one. */
export const withUpdates = (installed: Plugin[], offers: OfferedPlugin[]) =>
  installed.map((plugin) => ({ plugin, update: offers.find((o) => o.id === plugin.id && o.update) }));

export const available = (offers: OfferedPlugin[]) => offers.filter((o) => !o.installed);

/** "Instalar los 3" */
export const installAll = (n: number) => (n === 1 ? tr("Instalar") : tr("Instalar los {count}", { count: n }));

/** Where it came from, before or after installing it. */
export const originOf = (version: string, official: boolean) => (official ? tr("Versión {version}, de la lista oficial. Revisado.", { version }) : tr("Versión {version}, desde un archivo.", { version }));

/** What it is for, without repeating its own name: "Cuenta de ahorros. Versión 1.0.0". */
export function summaryOf(p: Pick<Plugin, "description" | "version" | "prices">, update?: string) {
  const about = p.description.replace(/\.$/, "");
  return [about, missesKey(p) && tr("Falta su clave"), update ? tr("Hay una versión nueva, la {update}", { update }) : tr("Versión {version}", { version: p.version })].filter(Boolean).join(". ");
}

/** Its site asks for a key and Keel has none that works. */
export const missesKey = (p: Pick<Plugin, "prices">) => Boolean(p.prices?.key && p.prices.key.state !== "saved");

/** The statements it understands: of banks or of platforms. */
export const readBy = (p: Plugin) => [...p.products.map((x) => x.name), ...p.platforms];

/** "Lee Nequi. Trae precios." */
export function doneBy(p: Plugin) {
  const read = readBy(p);
  return [read.length && tr("Lee {listed}.", { listed: listed(read) }), p.prices && tr("Trae precios de códigos como {example}.", { example: p.prices.example })].filter(Boolean).join(" ");
}
