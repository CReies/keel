import { locale } from "./current.ts";

/** `Nequi, Nu y Rappi`. */
export const listed = (names: string[]) => new Intl.ListFormat(locale, { type: "conjunction" }).format(names);
