import type { Language } from "../../api/types/language/Language";

/** Each one as it calls itself. A new one also needs its folder in `languages`, at the root of the project. */
export const LANGUAGES: Record<Language, string> = { es: "Español", en: "English", fr: "Français", de: "Deutsch", ru: "Русский" };

const isKnown = (code: string): code is Language => Object.hasOwn(LANGUAGES, code);

/** The first one Keel speaks, of those such as `fr-CA` that a device asks for. English is the one most people share. */
export function languageFor(tags: readonly string[]): Language {
  for (const tag of tags) {
    const code = tag.split("-")[0]!.toLowerCase();
    if (isKnown(code)) return code;
  }
  return "en";
}
