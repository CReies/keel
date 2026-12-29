import { afterEach, expect, test } from "vitest";
import { currencyName, currencyTitle, ofCurrency, oneName, sortCurrencies } from "./currencies.ts";
import { dayOf } from "../dates.ts";
import { formatDecimal, parseDecimal } from "./decimal.ts";
import { compact, format, parsePasted, parseAmount, formatInput, localNumber, pluralize, toInput } from "./money.ts";
import { COLOMBIA, isTaxed, setRegion } from "../region.ts";
import type { Region } from "../../../api/types/region/Region";

const live = (r: Partial<Region>) => setRegion({ ...COLOMBIA, region: { ...COLOMBIA.region, ...r }, tax_currency: r.currency ?? "COP" });
afterEach(() => setRegion(COLOMBIA));

const plain = (s: string) => s.replaceAll("\u00a0", " ");

test("formats pesos with thousands, and cents only if there are any", () => {
  expect(plain(format(125_000_000))).toBe("$ 1.250.000");
  expect(plain(format(-24))).toBe("−$ 0,24");
  expect(plain(format(17_741, "USD"))).toBe("US$ 177,41");
  expect(plain(format(100_000, "COP", true))).toBe("+$ 1.000");
  expect(plain(format(0, "COP", true))).toBe("$ 0");
});

test("tidies while typing", () => {
  expect(formatInput("1250000")).toBe("1.250.000");
  expect(formatInput("0012")).toBe("12");
  expect(formatInput("12,345")).toBe("12,34");
  expect(formatInput(",5")).toBe("0,5");
  expect(formatInput("1.25")).toBe("125");
  expect(formatInput("-500")).toBe("500");
  expect(formatInput("-500", true)).toBe("-500");
  expect(formatInput("abc")).toBe("");
});

test("reads exact cents", () => {
  expect(parseAmount("1.250.000")).toBe(125_000_000);
  expect(parseAmount("0,1")).toBe(10);
  expect(parseAmount("12,")).toBe(1_200);
  expect(parseAmount("-0,05")).toBe(-5);
  expect(parseAmount("")).toBeNull();
  expect(parseAmount("99.999.999.999.999.999")).toBeNull();
});

test("recognizes the decimal point when pasting", () => {
  expect(parsePasted("$ 1,250.50")).toBe("$ 1250,50");
  expect(parsePasted("1.250.000")).toBe("1.250.000");
  expect(parsePasted("1.250")).toBe("1.250");
});

test("round trip through the field", () => {
  for (const v of [1, 10, 100, 2_500_050, -2_500_050, 9_007_199_254_740_991]) expect(parseAmount(toInput(v))).toBe(v);
});

test("each region writes its numbers in its way", () => {
  live({ country: "MX", currency: "MXN", numbers: "point", tax: null });
  expect(plain(format(125_000_050))).toBe("$ 1,250,000.50");
  expect(plain(format(100_000, "USD"))).toBe("US$ 1,000");
  expect(plain(format(100_000, "COP"))).toBe("COP 1,000");
  expect(formatInput("1250000.129")).toBe("1,250,000.12");
  expect(formatInput("1,250")).toBe("1,250");
  expect(parseAmount("1,250.5")).toBe(125_050);
  expect(parsePasted("1.250,50")).toBe("1250.50");
  expect(parsePasted("1,250")).toBe("1,250");
  expect(parseDecimal("2,345.678912")).toBe("2345.678912");
  expect(formatDecimal("2345.678912")).toBe("2,345.678912");
  expect(plain(compact(4_500_000_00))).toBe("4.5 M");
  expect(localNumber(4.25, 1)).toBe("4.3");
  expect(pluralize(1250, "movimiento")).toBe("1,250 movimientos");
  live({ numbers: "space" });
  expect(plain(format(125_000_050))).toBe("$ 1 250 000,50");
  expect(parseAmount(formatInput("1250000,5"))).toBe(125_000_050);
  for (const numbers of ["comma", "point", "space"] as const) {
    live({ numbers });
    for (const v of [1, 10, 2_500_050, -2_500_050]) expect(parseAmount(toInput(v))).toBe(v);
  }
});

test("a currency without cents does not show them nor ask for them", () => {
  live({ country: "CL", currency: "CLP", tax: null });
  expect(plain(format(1_250_50))).toBe("$ 1.251");
  expect(plain(format(-40))).toBe("$ 0");
  expect(plain(format(1_250_50, "JPY"))).toBe("JPY 1.251");
  expect(formatInput("1250,50", false, 0)).toBe("1.250");
});

test("each currency has its name, without mistaking it for the main one", () => {
  expect([currencyTitle("COP"), currencyName("USD"), currencyName("EUR"), currencyName("MXN")]).toEqual(["Pesos", "dólares", "euros", "pesos mexicanos"]);
  expect([oneName("USD"), ofCurrency("USD"), ofCurrency("GBP"), ofCurrency("HNL")]).toEqual(["dólar", "del dólar", "de la libra esterlina", "del lempira hondureño"]);
  live({ country: null, currency: "CAD" });
  expect([currencyName("CAD"), currencyName("USD"), currencyName("COP")]).toEqual(["dólares", "dólares estadounidenses", "pesos colombianos"]);
  expect(sortCurrencies(["COP", "EUR", "CAD", "USD", "BRL", "COP"])).toEqual(["CAD", "USD", "EUR", "COP", "BRL"]);
});

test("the day is the one where the person lives, and the tax the one of its currency", () => {
  const late = Date.parse("2027-03-15T23:30:00-05:00") / 1000;
  expect([dayOf(late), isTaxed("COP"), isTaxed("USD"), isTaxed(undefined)]).toEqual(["2027-03-15", true, false, false]);
  live({ zone: "America/Santiago", tax: null });
  expect([dayOf(late), isTaxed("COP")]).toEqual(["2027-03-16", false]);
});
