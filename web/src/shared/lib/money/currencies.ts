import type { Currency } from "../../../api/types/shared/Currency";
import { mainCurrency } from "../region.ts";
import { language, locale } from "../../language/current.ts";

/** Those used without cents. An amount in one of them is still kept in cents. */
const WHOLE = new Set("BIF CLP DJF GNF ISK JPY KMF KRW PYG RWF UGX VND VUV XAF XOF XPF".split(" "));
export const hasCents = (c: Currency) => !WHOLE.has(c);
/** The closest amount that can be paid in this currency. */
export const roundIn = (cents: number, c: Currency) => (hasCents(c) ? cents : Math.sign(cents) * Math.round(Math.abs(cents) / 100) * 100 || 0);

/** How each one is written where it is the main one. The others go with their code. */
const SIGN: Partial<Record<Currency, string>> = {
  ARS: "$", BOB: "Bs", BRL: "R$", CLP: "$", CNY: "¥", COP: "$", CRC: "₡", CUP: "$", DOP: "RD$", EUR: "€", GBP: "£", GTQ: "Q",
  HNL: "L", JPY: "¥", MXN: "$", NIO: "C$", PAB: "B/.", PEN: "S/", PYG: "₲", SVC: "₡", USD: "$", UYU: "$", VES: "Bs.", XAF: "FCFA",
};
/** Next to another main one, without being mistaken for it. */
const BESIDE: Partial<Record<Currency, string>> = { USD: "US$", EUR: "€", GBP: "£" };

export const signOf = (c: Currency) => (c === mainCurrency() ? SIGN : BESIDE)[c] ?? c;

/** Read the first time one is written: it takes a while, and most openings do not need them. */
let names: Intl.DisplayNames | undefined;
/** `peso colombiano`. */
export const fullName = (c: Currency) => (names ??= new Intl.DisplayNames([locale], { type: "currency" })).of(c) ?? c;
export const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);
/** `Peso colombiano (COP)`, to choose it among all. */
export const optionName = (c: Currency) => `${capitalize(fullName(c))} (${c})`;

const inPlural = (c: Currency) =>
  new Intl.NumberFormat(locale, { style: "currency", currency: c, currencyDisplay: "name" }).formatToParts(5).find((p) => p.type === "currency")?.value ?? c;

const first = (name: string) => name.split(" ")[0]!;
/** In Spanish, `pesos` is enough for the main one and for the usual ones, unless it is also what the main one is called. */
function isKnownAs(c: Currency) {
  if (language !== "es") return false;
  const main = mainCurrency();
  return c === main || ((c === "USD" || c === "EUR") && first(fullName(c)) !== first(fullName(main)));
}

/** After "in", these two change the ending of the name: there, its code. */
const DECLINES = language === "de" || language === "ru";

/** `pesos`, `dólares`, `pesos mexicanos`. */
export function currencyName(c: Currency): string {
  if (DECLINES) return c;
  const name = inPlural(c);
  return isKnownAs(c) ? first(name) : name;
}
/** `Pesos`. */
export const currencyTitle = (c: Currency) => capitalize(currencyName(c));
/** `dólar`, of each one. */
export const oneName = (c: Currency) => (isKnownAs(c) ? first(fullName(c)) : fullName(c));

/** They end in A and are still "el": `el lempira`. */
const MASCULINE = ["lempira", "balboa", "kwacha"];
const isFeminine = (c: Currency) => {
  const word = first(oneName(c));
  return word.endsWith("a") && !MASCULINE.includes(word);
};
/** `del dólar`, `de la libra esterlina`. Other languages have cases and genders of their own: there, its code. */
export const ofCurrency = (c: Currency) => (language === "es" ? `${isFeminine(c) ? "de la" : "del"} ${oneName(c)}` : c);
/** `el dólar`. */
export const theCurrency = (c: Currency) => (language === "es" ? `${isFeminine(c) ? "la" : "el"} ${oneName(c)}` : c);

/** The main one, the usual ones and then the rest by name. */
export function sortCurrencies(list: Iterable<Currency>): Currency[] {
  const usual = [mainCurrency(), "USD", "EUR"];
  const place = (c: Currency) => (usual.includes(c) ? usual.indexOf(c) : usual.length);
  return [...new Set(list)].sort((a, b) => place(a) - place(b) || fullName(a).localeCompare(fullName(b), locale));
}
