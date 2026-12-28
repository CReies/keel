import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";

/** What is installed, with its new version if there is one. */
export const withUpdates = (installed: Plugin[], offers: OfferedPlugin[]) =>
  installed.map((plugin) => ({ plugin, update: offers.find((o) => o.id === plugin.id && o.update)?.version }));

export const available = (offers: OfferedPlugin[]) => offers.filter((o) => !o.installed);

/** "Nequi, Nu y Rappi" */
export const listed = (names: string[]) => new Intl.ListFormat("es", { type: "conjunction" }).format(names);

const COUNT = ["", "", " los dos", " los tres", " los cuatro", " los cinco"];
/** "Instalar los tres" */
export const installAll = (n: number) => `Instalar${n > 5 ? " todos" : COUNT[n]}`;

/** Where it came from, before or after installing it. */
export const originOf = (version: string, official: boolean) => `Versión ${version}, ${official ? "de la lista oficial. Revisado." : "desde un archivo."}`;

/** What it is for, without repeating its own name: "Cuenta de ahorros. Versión 1.0.0". */
export function summaryOf(p: Pick<Plugin, "description" | "version">, update?: string) {
  const about = p.description.replace(/\.$/, "");
  return [about, update ? `Hay una versión nueva, la ${update}` : `Versión ${p.version}`].filter(Boolean).join(". ");
}
