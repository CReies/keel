import { expect, test } from "vitest";
import type { CountryOption } from "../../../api/types/region/CountryOption";
import { COLOMBIA } from "../../../shared/lib/region.ts";
import { countryName, draftOf, errorsOf, proposalText, regionOf, summaryOf, withCountry, zoneName } from "./region.ts";

const chile: CountryOption = {
  region: { country: "CL", currency: "CLP", zone: "America/Santiago", numbers: "comma", tax: null },
  zones: ["America/Santiago", "Pacific/Easter"],
};
const draft = draftOf(COLOMBIA.region);

test("what is not touched is sent as it came", () => {
  expect(regionOf(draft)).toEqual(COLOMBIA.region);
});

test("a country brings the rest, and another place none of it", () => {
  expect(regionOf(withCountry(draft, "CL", [chile]))).toEqual(chile.region);
  expect(regionOf(withCountry(draft, null, [chile]))).toEqual({ ...COLOMBIA.region, country: null, tax: null });
});

test("the tax needs a name and a percentage", () => {
  expect(errorsOf(draft)).toEqual({ name: undefined, percent: undefined });
  for (const percent of ["", "0", "101", "mucho"]) expect(errorsOf({ ...draft, percent }).percent).toBeDefined();
  expect(errorsOf({ ...draft, taxName: " " }).name).toBeDefined();
  expect(errorsOf({ ...draft, taxed: false, percent: "", taxName: "" })).toEqual({ name: undefined, percent: undefined });
});

test("countries and zones are said in Spanish", () => {
  expect([countryName("CO"), countryName("DO"), countryName(null)]).toEqual(["Colombia", "República Dominicana", "Otro país"]);
  expect(["America/Bogota", "America/Argentina/Buenos_Aires", "Europe/Madrid"].map(zoneName)).toEqual(["Bogotá", "Buenos Aires", "Madrid"]);
  expect([summaryOf(COLOMBIA.region), proposalText(chile.region)]).toEqual(["Colombia, pesos", "Chile, peso chileno"]);
});
