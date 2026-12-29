import type { CountryOption } from "../../../api/types/region/CountryOption";
import type { NumberStyle } from "../../../api/types/region/NumberStyle";
import type { Region } from "../../../api/types/region/Region";
import { capitalize, currencyName, fullName } from "../../../shared/lib/money/currencies.ts";
import { formatDecimal, parseRate } from "../../../shared/lib/money/decimal.ts";
import { tr } from "../../../shared/language/tr.ts";
import { language, locale } from "../../../shared/language/current.ts";

const COUNTRIES = new Intl.DisplayNames([locale], { type: "region" });
export const countryName = (code: string | null) => (code ? (COUNTRIES.of(code) ?? code) : tr("Otro país"));

/** The zones are named after a city in English and without accents: these are the ones that change in Spanish. */
const CITIES: Record<string, string> = {
  "America/Argentina/Cordoba": "Córdoba",
  "America/Argentina/Tucuman": "Tucumán",
  "America/Asuncion": "Asunción",
  "America/Bogota": "Bogotá",
  "America/Cancun": "Cancún",
  "America/Ciudad_Juarez": "Ciudad Juárez",
  "America/Havana": "La Habana",
  "America/Los_Angeles": "Los Ángeles",
  "America/Mazatlan": "Mazatlán",
  "America/Merida": "Mérida",
  "America/Mexico_City": "Ciudad de México",
  "America/New_York": "Nueva York",
  "America/Panama": "Panamá",
  "Atlantic/Canary": "Canarias",
  "Pacific/Easter": "Isla de Pascua",
  "Pacific/Galapagos": "Galápagos",
};
export function zoneName(zone: string): string {
  if (zone === "Etc/UTC") return tr("Hora universal (UTC)");
  const own = language === "es" ? CITIES[zone] : undefined;
  return own ?? (zone.split("/").at(-1) ?? zone).replaceAll("_", " ");
}

export const NUMBERS: [NumberStyle, string][] = [
  ["comma", "1.234,56"],
  ["point", "1,234.56"],
  ["space", "1\u00a0234,56"],
];

/** `Chile, pesos chilenos` or `Colombia, pesos`. */
export const summaryOf = (r: Region) => `${countryName(r.country)}, ${currencyName(r.currency)}`;
/** In full, for who has not chosen yet. */
export const proposalText = (r: Region) => (r.country ? `${countryName(r.country)}, ${fullName(r.currency)}` : capitalize(fullName(r.currency)));

export interface RegionDraft extends Omit<Region, "tax"> {
  taxed: boolean;
  taxName: string;
  percent: string;
}

export const draftOf = ({ tax, ...r }: Region): RegionDraft => ({ ...r, taxed: tax !== null, taxName: tax?.name ?? "", percent: tax ? formatDecimal(tax.percent) : "" });

/** Choosing a country fills in the rest. Out of the list, what there was stays, without a tax of another place. */
export function withCountry(d: RegionDraft, code: string | null, countries: CountryOption[]): RegionDraft {
  const option = countries.find((c) => c.region.country === code);
  return option ? draftOf(option.region) : { ...d, country: null, taxed: false };
}

export function errorsOf(d: RegionDraft) {
  const percent = parseRate(d.percent);
  return {
    name: d.taxed && !d.taxName.trim() ? tr("Escribe cómo se llama.") : undefined,
    percent: d.taxed && (percent === null || !(Number(percent) > 0 && Number(percent) <= 100)) ? tr("Escribe un porcentaje, como {number}.", { number: formatDecimal("0.4") }) : undefined,
  };
}

export const regionOf = ({ taxed, taxName, percent, ...r }: RegionDraft): Region => ({
  ...r,
  tax: taxed ? { name: taxName.trim(), percent: parseRate(percent)! } : null,
});
