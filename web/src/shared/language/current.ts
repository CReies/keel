import type { Language } from "../../api/types/language/Language";
import { languageFor } from "./languages.ts";

const KEY = "keel-language";

function read(): Language {
  // Outside a browser, as in the tests, the texts are those of the code.
  if (typeof localStorage === "undefined" || typeof navigator === "undefined") return "es";
  const kept = localStorage.getItem(KEY);
  if (kept) return languageFor([kept]);
  // Whoever used Keel here before there was a choice was reading it in Spanish.
  const before = Object.keys(localStorage).some((k) => k.startsWith("keel-region-"));
  const first = before ? "es" : languageFor(navigator.languages);
  // Kept from the first time: later on, whoever is new would look like one of those from before.
  localStorage.setItem(KEY, first);
  return first;
}

/** It does not change while the page is open: choosing another one opens it again. */
export const language: Language = read();

/** For dates, names of countries and currencies, and order. Keel began with the Spanish of Colombia. */
export const locale = language === "es" ? "es-CO" : language;

/** The next time the page opens, and from now on, this browser speaks it. */
export function speak(next: Language) {
  localStorage.setItem(KEY, next);
  if (next !== language) location.reload();
}
