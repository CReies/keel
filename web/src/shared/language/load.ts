import { language } from "./current.ts";
import { setCatalog } from "./tr.ts";

/** Each language is in a file of its own, that only who reads it downloads. Spanish is already in the code. */
const LOADERS = {
  en: () => import("virtual:language/en"),
  fr: () => import("virtual:language/fr"),
  de: () => import("virtual:language/de"),
  ru: () => import("virtual:language/ru"),
};

export async function loadLanguage() {
  if (language === "es") return;
  try {
    setCatalog((await LOADERS[language]()).default);
  } catch {
    // Without a connection, and never opened before: Spanish is better than nothing.
  }
}
