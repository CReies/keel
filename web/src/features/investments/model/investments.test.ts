import { expect, test } from "vitest";
import { percentText, priceOf, priceOn, unitsFor } from "./investments.ts";

test("calculates like the server", () => {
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
