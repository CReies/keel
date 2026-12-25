import { expect, test } from "vitest";
import { formatInput, parsePasted } from "../shared/lib/money.ts";
import { formatDecimal, fromPesos, parseDecimal, toPesos } from "../shared/lib/decimal.ts";
import { percentText, priceOf, priceOn, unitsFor } from "./model.ts";

test("reads and writes units without losing a digit", () => {
  expect(parseDecimal("2.345,678912")).toBe("2345.678912");
  expect(parseDecimal("0,00000001")).toBe("0.00000001");
  expect(parseDecimal("12,50")).toBe("12.5");
  expect(parseDecimal("12,")).toBe("12");
  for (const bad of ["", ",5", "abc", "12345678901", "1,123456789"]) expect(parseDecimal(bad)).toBeNull();
  expect(formatDecimal("2345.678912")).toBe("2.345,678912");
  expect(formatDecimal("3500")).toBe("3.500");
});

test("typing and pasting keep the decimals of a price", () => {
  expect(formatInput("2345,678912123", false, 8)).toBe("2.345,67891212");
  expect(parsePasted("2345.678912", 8)).toBe("2345,678912");
  expect(parsePasted("2.345", 8)).toBe("2.345");
});

test("calculates like the server", () => {
  expect(toPesos(320_00, "3472.7")).toBe(1_111_264_00);
  expect(toPesos(-1, "3472.7")).toBe(-34_73);
  expect(fromPesos(1_111_264_00, "3472.7")).toBe(320_00);
  expect(unitsFor(100_000_00, "2345.678912")).toBe("42.63158077");
  expect(priceOf(25_000_00, "10")).toBe(2_500_00);
  expect(priceOf(25_000_00, "0")).toBe(0);
});

test("a price that is too old does not suggest units", () => {
  const prices = [{ date: "2027-03-10", price: "100", source: "official" as const }];
  expect(priceOn(prices, "2027-03-12")?.price).toBe("100");
  expect(priceOn(prices, "2027-03-09")).toBeUndefined();
  expect(priceOn(prices, "2027-03-18")).toBeUndefined();
});

test("shows the gain as a percentage", () => {
  expect(percentText(43, 1000)).toBe("4,3 %");
  expect(percentText(-5, 1000)).toBe("−0,5 %");
  expect(percentText(5, 0)).toBe("");
});
