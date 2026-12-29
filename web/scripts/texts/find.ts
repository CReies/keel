/** The texts that the code of the web and of the app says, each with the part of Keel it belongs to. */
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join, sep } from "node:path";
import { parseSync } from "vite";
import { SCENE_NAME, SUGGESTIONS, THEMES } from "../../src/features/appearance/model/themes.ts";

export type Found = { texts: Map<string, string>; plurals: Map<string, string> };
type Node = { type: string; [key: string]: unknown };

const WEB = join(import.meta.dirname, "../../src");
/** Where the app calls a part otherwise than the web. */
const SAME: Record<string, string> = { core: "shared", app: "shared", importing: "import", login: "session", people: "session", look: "appearance", panel: "dashboard",
  // `categories.json` is the server's: the ones everyone starts with.
  categories: "category" };
const APP = join(import.meta.dirname, "../../../android/app/src/main/kotlin/io/creies/keel");
const filesIn = (folder: string, kind: RegExp) => (existsSync(folder) ? readdirSync(folder, { recursive: true, encoding: "utf8" }).filter((f) => kind.test(f)) : []);

const isNode = (v: unknown): v is Node => typeof v === "object" && v !== null && "type" in v;
const inside = (n: Node) => Object.values(n).flat().filter(isNode);
/** Also both sides of a choice: `rich(late ? "…" : "…")`. */
function literals(n: Node): string[] {
  if (n.type === "Literal" && typeof n.value === "string") return [n.value];
  return n.type === "ConditionalExpression" ? [n.consequent, n.alternate].filter(isNode).flatMap(literals) : [];
}

export function textsOfWeb(): Found {
  const found: Found = { texts: new Map(), plurals: new Map() };
  // Their names come from `themes`, and not from a call.
  for (const t of [...THEMES, ...Object.values(SUGGESTIONS).flat()]) found.texts.set(t.name, "appearance");
  for (const name of Object.values(SCENE_NAME)) found.texts.set(name, "appearance");
  for (const f of filesIn(WEB, /(?<!\.test|\.d)\.tsx?$/)) {
    const [top, feature] = f.split(sep);
    const part = top === "features" ? (SAME[feature!] ?? feature!) : "shared";
    const visit = (n: Node) => {
      const { callee, arguments: given } = n as { callee?: { name?: string }; arguments?: Node[] };
      if (n.type === "CallExpression" && given?.[0]) {
        if (callee?.name === "tr" || callee?.name === "rich") for (const text of literals(given[0])) found.texts.set(text, part);
        if ((callee?.name === "plural" || callee?.name === "pluralize") && given[1])
          for (const one of literals(given[1])) found.plurals.set(one, given[2] ? literals(given[2])[0]! : `${one}s`);
      }
      inside(n).forEach(visit);
    };
    visit(parseSync(f, readFileSync(join(WEB, f), "utf8")).program as unknown as Node);
  }
  return found;
}

const TEXT = String.raw`"((?:[^"\\]|\\.)*)"`;
const unescaped = (text: string) => JSON.parse(`"${text.replaceAll("\\$", "$").replaceAll("\\'", "'")}"`) as string;

/** The names of a list that also travels, written without `tr`: they would always be read in Spanish. */
export const forgottenInApp = () =>
  filesIn(APP, /(?<!Language)\.kt$/).flatMap((f) =>
    [...readFileSync(join(APP, f), "utf8").matchAll(/@SerialName\("[^"]*"\) \w+\((?:"[^"]*", )?"([^"]*(?:[ áéíóúñ])[^"]*)"/g)].map(([, text]) => `${f} does not translate «${text}»`),
  );

export function textsOfApp(): Found {
  const found: Found = { texts: new Map(), plurals: new Map() };
  for (const f of filesIn(APP, /\.kt$/)) {
    const [top] = f.split(sep);
    const part = top!.endsWith(".kt") ? "shared" : (SAME[top!] ?? top!);
    const code = readFileSync(join(APP, f), "utf8");
    for (const [, text] of code.matchAll(new RegExp(String.raw`\b(?:tr|rich)\(\s*${TEXT}`, "g"))) found.texts.set(unescaped(text!), part);
    for (const [, one, many] of code.matchAll(new RegExp(String.raw`\bplural(?:ize)?\([^"\n]*?,\s*${TEXT}(?:,\s*${TEXT})?`, "g"))) found.plurals.set(unescaped(one!), many ? unescaped(many) : `${unescaped(one!)}s`);
  }
  return found;
}
