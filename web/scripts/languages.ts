/** Puts together the files of each folder of `languages`, for the page to import them as one. */
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import type { Plugin } from "vite";

export const FOLDER = join(import.meta.dirname, "../../languages");
/** These are only for the server. */
const OF_SERVER = ["server.json", "categories.json"];

const read = (path: string) => JSON.parse(readFileSync(path, "utf8")) as Record<string, unknown>;

/** The files with the texts that the web and the app share, one for each part of Keel. */
export const partsOf = (code: string) => readdirSync(join(FOLDER, code)).filter((f) => f.endsWith(".json") && f !== "plurals.json" && !OF_SERVER.includes(f));

export function catalogOf(code: string) {
  const texts = Object.assign({}, ...partsOf(code).map((f) => read(join(FOLDER, code, f)))) as Record<string, string>;
  return { texts, plurals: read(join(FOLDER, code, "plurals.json")) as Record<string, Partial<Record<Intl.LDMLPluralRule, string>>> };
}

const NAME = "virtual:language/";

export const languages = (): Plugin => ({
  name: "keel-languages",
  resolveId: (id) => (id.startsWith(NAME) ? `\0${id}` : undefined),
  load(id) {
    if (!id.startsWith(`\0${NAME}`)) return;
    const code = id.slice(NAME.length + 1);
    for (const f of [...partsOf(code), "plurals.json"]) this.addWatchFile(join(FOLDER, code, f));
    // Faster to read for the browser than the same thing written as code.
    return `export default JSON.parse(${JSON.stringify(JSON.stringify(catalogOf(code)))})`;
  },
});
