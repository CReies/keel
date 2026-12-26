import { expect, test } from "vitest";
import { clock, parseUsd, usd, usdInput } from "../model/banker.ts";

test("dollars go back and forth without losing a millionth", () => {
  for (const [text, micros] of [["5", 5_000_000], ["0,10", 100_000], ["0,0045", 4_500], ["12,5", 12_500_000]] as const) {
    expect(parseUsd(text)).toBe(micros);
    expect(parseUsd(usdInput(micros))).toBe(micros);
  }
  expect(usdInput(100_000)).toBe("0,10");
  expect(usdInput(5_000_000)).toBe("5");
  for (const bad of ["", "-1", "1.000,5", "a", "0,1234567"]) expect(parseUsd(bad)).toBeNull();
});

test("a small expense is not shown as zero", () => {
  expect(usd(0)).toBe("0,00 USD");
  expect(usd(150)).toBe("menos de 0,01 USD");
  expect(usd(1_234_000)).toBe("1,23 USD");
  expect(clock(67)).toBe("1:07");
});
