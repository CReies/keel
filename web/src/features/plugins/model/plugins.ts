import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";

/** What is installed, with the one that would replace it if there is a newer one. */
export const withUpdates = (installed: Plugin[], offers: OfferedPlugin[]) =>
  installed.map((plugin) => ({ plugin, update: offers.find((o) => o.id === plugin.id && o.update) }));

export const available = (offers: OfferedPlugin[]) => offers.filter((o) => !o.installed);

/** "Nequi, Nu y Rappi" */
export const listed = (names: string[]) => new Intl.ListFormat("es", { type: "conjunction" }).format(names);

const COUNT = ["", "", " los dos", " los tres", " los cuatro", " los cinco"];
/** "Instalar los tres" */
export const installAll = (n: number) => `Instalar${n > 5 ? " todos" : COUNT[n]}`;

/** Where it came from, before or after installing it. */
export const originOf = (version: string, official: boolean) => `Versión ${version}, ${official ? "de la lista oficial. Revisado." : "desde un archivo."}`;

/** What it is for, without repeating its own name: "Cuenta de ahorros. Versión 1.0.0". */
export function summaryOf(p: Pick<Plugin, "description" | "version" | "prices">, update?: string) {
  const about = p.description.replace(/\.$/, "");
  return [about, missesKey(p) && "Falta su clave", update ? `Hay una versión nueva, la ${update}` : `Versión ${p.version}`].filter(Boolean).join(". ");
}

/** Its site asks for a key and Keel has none that works. */
export const missesKey = (p: Pick<Plugin, "prices">) => Boolean(p.prices?.key && p.prices.key.state !== "saved");

/** The statements it understands: of banks or of platforms. */
export const readBy = (p: Plugin) => [...p.products.map((x) => x.name), ...p.platforms];

/** "Lee Nequi. Trae precios." */
export function doneBy(p: Plugin) {
  const read = readBy(p);
  return [read.length && `Lee ${listed(read)}.`, p.prices && `Trae precios de códigos como ${p.prices.example}.`].filter(Boolean).join(" ");
}
