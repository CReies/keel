import { expect, test } from "vitest";
import { formatDecimal, fromPesos, parseDecimal, toPesos } from "./decimal.ts";
import { formatInput, parsePasted } from "./money.ts";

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

test("changes the currency like the server", () => {
  expect(toPesos(320_00, "3472.7")).toBe(1_111_264_00);
  expect(toPesos(-1, "3472.7")).toBe(-34_73);
  expect(fromPesos(1_111_264_00, "3472.7")).toBe(320_00);
});
