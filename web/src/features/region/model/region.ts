import type { CountryOption } from "../../../api/types/CountryOption";
import type { NumberStyle } from "../../../api/types/NumberStyle";
import type { Region } from "../../../api/types/Region";
import { capitalize, currencyName, fullName } from "../../../shared/lib/currencies.ts";
import { formatDecimal, parseRate } from "../../../shared/lib/decimal.ts";

const COUNTRIES = new Intl.DisplayNames(["es-CO"], { type: "region" });
export const countryName = (code: string | null) => (code ? (COUNTRIES.of(code) ?? code) : "Otro país");

/** The zones are named after a city in English and without accents: these are the ones that change. */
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
  "Etc/UTC": "Hora universal (UTC)",
  "Pacific/Easter": "Isla de Pascua",
  "Pacific/Galapagos": "Galápagos",
};
export const zoneName = (zone: string) => CITIES[zone] ?? (zone.split("/").at(-1) ?? zone).replaceAll("_", " ");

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
    name: d.taxed && !d.taxName.trim() ? "Escribe cómo se llama." : undefined,
    percent: d.taxed && (percent === null || !(Number(percent) > 0 && Number(percent) <= 100)) ? `Escribe un porcentaje, como ${formatDecimal("0.4")}.` : undefined,
  };
}

export const regionOf = ({ taxed, taxName, percent, ...r }: RegionDraft): Region => ({
  ...r,
  tax: taxed ? { name: taxName.trim(), percent: parseRate(percent)! } : null,
});
