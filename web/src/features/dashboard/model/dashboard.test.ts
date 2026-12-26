import { expect, test } from "vitest";
import { monthOf, pairName, periodPath, rangeOf, readPeriod, step, titleOf, yearOf } from "./period.ts";
import { accumulate, heightOf, scaleOf } from "./series.ts";

const today = "2027-03-15";

test("the period survives in the address", () => {
  for (const p of [monthOf(today), monthOf("2027-02-10", "year"), yearOf(today), rangeOf("2027-01-05", "2027-01-20", "year"), rangeOf("2027-02-01", "2027-02-28", "previous")]) {
    expect(readPeriod(periodPath(p, today).slice(1), today)).toEqual(p);
  }
  expect(periodPath(monthOf(today), today)).toBe("/");
});

test("an odd address shows the current month", () => {
  for (const s of ["?desde=2027-02-30&hasta=2027-03-01", "?desde=2027-03-02&hasta=2027-03-01", "?desde=x&hasta=y", "?desde=2027-01-01"]) {
    expect(readPeriod(s, today)).toEqual(monthOf(today));
  }
});

test("moves by whole periods", () => {
  expect(step(monthOf("2027-01-31"), 1)).toEqual(monthOf("2027-02-01"));
  expect(step(monthOf("2027-01-31"), -1).to).toBe("2026-12-31");
  expect(step(yearOf(today), -1)).toEqual(yearOf("2026-06-01"));
  expect(step(rangeOf("2027-03-08", "2027-03-14", "previous"), -1)).toMatchObject({ from: "2027-03-01", to: "2027-03-07" });
});

test("names the period and its pair", () => {
  expect(titleOf(monthOf(today), today)).toBe("de marzo");
  expect(titleOf(monthOf("2026-03-01"), today)).toBe("de marzo de 2026");
  expect(titleOf(yearOf(today), today)).toBe("de 2027");
  expect(pairName(monthOf(today), { from: "2027-02-01", to: "2027-02-15" })).toBe("febrero");
  expect(pairName(monthOf(today, "year"), { from: "2026-03-01", to: "2026-03-15" })).toBe("marzo de 2026");
  expect(pairName(yearOf(today), { from: "2026-01-01", to: "2026-03-15" })).toBe("2026");
});

test("accumulates every day, with and without expenses", () => {
  expect(accumulate([{ date: "2027-02-28", total: 5 }, { date: "2027-03-02", total: 7 }], "2027-02-27", "2027-03-03")).toEqual([0, 5, 5, 12, 12]);
});

test("the scale holds every value with round marks", () => {
  expect(scaleOf([0, 1_234_000_00]).ticks).toEqual([0, 500_000_00, 1_000_000_00, 1_500_000_00]);
  for (const values of [[0], [5], [-300, 200], [1e15, 1e15 + 1], [-9_007_199_254_740_991, 9_007_199_254_740_991], [100, 100]]) {
    for (const zero of [true, false]) {
      const s = scaleOf(values, zero);
      for (const v of values) {
        expect(heightOf(v, s)).toBeGreaterThanOrEqual(0);
        expect(heightOf(v, s)).toBeLessThanOrEqual(100);
      }
      expect(s.ticks.length).toBeLessThan(8);
    }
  }
});
