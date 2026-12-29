import { locale } from "./current.ts";
import { fill, type Values } from "./fill.ts";

/** By the Spanish text, its translation. What is counted has a form for each case of the language. */
export type Catalog = { texts: Record<string, string>; plurals: Record<string, Partial<Record<Intl.LDMLPluralRule, string>>> };

let { texts, plurals }: Catalog = { texts: {}, plurals: {} };

/** Before anything else is read: many texts are said once, when their file is. */
export function setCatalog(c: Catalog) {
  ({ texts, plurals } = c);
}

/** The text in the language of who reads. It is written in Spanish, and one that is missing stays that way. */
export function tr(text: string, values?: Values): string {
  const said = texts[text] ?? text;
  return values ? fill(said, values) : said;
}

const rules = new Intl.PluralRules(locale);
/** `movimiento` or `movimientos`, as many as there are. */
export function plural(n: number, one: string, many = `${one}s`): string {
  const forms = plurals[one];
  return forms?.[rules.select(n)] ?? forms?.other ?? (n === 1 ? one : many);
}
