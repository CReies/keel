/**
 * Checks that every text of the web and the app is in every language, and that none is left over. With `--write` the
 * ones that are missing go, in Spanish, to `languages/pending.json`: once translated, `--take` puts them in their place.
 */
import { existsSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { catalogOf, FOLDER, partsOf } from "./languages.ts";
import type { Catalog } from "../src/shared/language/tr.ts";
import { forgottenInApp, textsOfApp, textsOfWeb, type Found } from "./texts/find.ts";

const PENDING = join(FOLDER, "pending.json");
const codes = readdirSync(FOLDER, { withFileTypes: true }).filter((d) => d.isDirectory() && d.name !== "es").map((d) => d.name);
const holes = (text: string) => [...new Set(text.match(/\{\w+\}/g))].sort().join();
const sorted = (o: Record<string, unknown>) => Object.fromEntries(Object.entries(o).sort(([a], [b]) => (a < b ? -1 : 1)));
const save = (path: string, o: Record<string, unknown>) => writeFileSync(path, `${JSON.stringify(sorted(o), null, 2)}\n`);
const read = <T>(path: string) => JSON.parse(readFileSync(path, "utf8")) as Record<string, T>;

/** The web first: what both say is filed under the part of the web that says it. */
const found: Found = { texts: new Map(), plurals: new Map() };
for (const { texts, plurals } of [textsOfWeb(), textsOfApp()]) {
  for (const [text, part] of texts) if (!found.texts.has(text)) found.texts.set(text, part);
  for (const [one, many] of plurals) found.plurals.set(one, many);
}

/** `{ part: { text: { en, fr… } } }`, and the plurals with their forms. */
type Pending = { texts: Record<string, Record<string, Record<string, string>>>; plurals: Record<string, Record<string, Record<string, string>>> };

if (process.argv.includes("--take") && existsSync(PENDING)) {
  const { texts, plurals } = JSON.parse(readFileSync(PENDING, "utf8")) as Pending;
  for (const code of codes) {
    for (const [part, list] of Object.entries(texts)) {
      const path = join(FOLDER, code, `${part}.json`);
      const said = Object.fromEntries(Object.entries(list).map(([text, all]) => [text, all[code]]).filter(([, v]) => v));
      save(path, { ...(existsSync(path) && read<string>(path)), ...said });
    }
    const path = join(FOLDER, code, "plurals.json");
    save(path, { ...read(path), ...Object.fromEntries(Object.entries(plurals).map(([one, all]) => [one, all[code]])) });
  }
  rmSync(PENDING);
}

const wrong: string[] = forgottenInApp();
const pending: Pending = { texts: {}, plurals: {} };

function checkTexts(code: string, said: Record<string, string>) {
  for (const [text, part] of found.texts) {
    if (said[text]) {
      if (holes(said[text]) !== holes(text)) wrong.push(`${code} has other values in «${text}»`);
      continue;
    }
    wrong.push(`${code} does not say «${text}»`);
    ((pending.texts[part] ??= {})[text] ??= {})[code] = "";
  }
}

function checkPlurals(code: string, said: Catalog["plurals"]) {
  const needed = new Intl.PluralRules(code).resolvedOptions().pluralCategories;
  for (const [one, many] of found.plurals) {
    if (needed.every((c) => said[one]?.[c])) continue;
    wrong.push(`${code} does not count «${one}, ${many}»`);
    (pending.plurals[one] ??= {})[code] = Object.fromEntries(needed.map((c) => [c, ""]));
  }
  for (const one of Object.keys(said)) if (!found.plurals.has(one)) wrong.push(`Nobody counts «${one}», in ${code}`);
}

function checkLeftOver(code: string, file: string) {
  for (const text of Object.keys(read(join(FOLDER, code, file)))) if (!found.texts.has(text)) wrong.push(`Nobody says «${text}», in ${code}/${file}`);
}

for (const code of codes) {
  const { texts, plurals } = catalogOf(code);
  checkTexts(code, texts);
  checkPlurals(code, plurals);
  for (const file of partsOf(code)) checkLeftOver(code, file);
}
if (process.argv.includes("--write")) writeFileSync(PENDING, `${JSON.stringify(pending, null, 2)}\n`);

if (wrong.length) {
  console.error(wrong.slice(0, 40).join("\n"));
  process.exitCode = 1;
}
console.log(`${found.texts.size} texts and ${found.plurals.size} plurals in ${codes.length} languages, ${wrong.length} to fix`);
