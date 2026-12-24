import { expect, test } from "vitest";
import { format, parsePasted, parseAmount, formatInput, toInput } from "./money.ts";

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
