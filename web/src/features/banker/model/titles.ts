import { tr } from "../../../shared/language/tr.ts";

/** A conversation is called as it starts. Those that start without words have a name of Keel, always kept in Spanish. */
const WORDLESS: Record<string, string> = { "Nota de voz": tr("Nota de voz"), Foto: tr("Foto") };
export const titleOf = (title: string) => WORDLESS[title] ?? title;
