import { expect, test } from "vitest";
import type { Recurrence } from "../../../api/types/schedules/Recurrence";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import { relativeDay } from "../../../shared/lib/dates.ts";
import { draftOfDates, everyLabel, frequencyText, monthEndQuestion, percentUp, recurrenceOf, rounded, weeksOf } from "./schedules.ts";

const r = (unit: Recurrence["unit"], start: string, extra: Partial<Recurrence> = {}): Recurrence => ({ unit, start, every: 1, month_end: false, until: null, ...extra });

test("says how often it happens", () => {
  expect(frequencyText(r("month", "2027-01-05"))).toBe("Cada mes, el día 5");
  expect(frequencyText(r("month", "2027-01-31"))).toBe("Cada mes, el último día");
  expect(frequencyText(r("month", "2027-02-28", { month_end: true, every: 3 }))).toBe("Cada 3 meses, el último día");
  expect(frequencyText(r("year", "2028-02-29"))).toBe("Cada año, el 29 de febrero");
  expect(frequencyText(r("week", "2027-01-05", { every: 2 }))).toBe("Cada 2 semanas");
  expect(frequencyText(r("half_month", "2027-01-15"))).toBe("El 15 y el 30 de cada mes");
  expect(frequencyText(r("half_month", "2027-02-28", { month_end: true }))).toBe("El 15 y el último día de cada mes");
  expect(frequencyText(r("half_month", "2027-01-20"))).toBe("El 5 y el 20 de cada mes");
  expect(everyLabel("week")).toBe("Cada cuántas semanas");
  expect(everyLabel("half_month")).toBeNull();
});

test("asks about the end of the month only if there is a doubt", () => {
  expect(monthEndQuestion("month", "2027-02-28")).not.toBeNull();
  expect(monthEndQuestion("month", "2028-02-28")).toBeNull();
  expect(monthEndQuestion("month", "2027-01-31")).toBeNull();
  expect(monthEndQuestion("half_month", "2027-01-15")).not.toBeNull();
  expect(monthEndQuestion("year", "2027-04-30")).toBeNull();
});

test("editing without touching the dates keeps the original ones", () => {
  const recurrence = r("month", "2027-01-31");
  const s = { recurrence, pending: [], next: { date: "2027-02-28", amount: 1 } } as unknown as Schedule;
  const initial = draftOfDates(s, "2027-02-10");
  expect(initial.start).toBe("2027-02-28");
  expect(recurrenceOf(initial, initial, s)).toEqual(recurrence);
  expect(recurrenceOf({ ...initial, until: "2027-12-31" }, initial, s)).toEqual({ ...recurrence, until: "2027-12-31" });
  expect(recurrenceOf({ ...initial, every: "2" }, initial, s)).toEqual(r("month", "2027-02-28", { every: 2, month_end: true }));
  expect(recurrenceOf({ ...initial, start: "2027-03-05" }, initial, s)).toEqual(r("month", "2027-03-05"));
  expect(recurrenceOf({ ...initial, every: "0" }, initial, s)).toBeNull();
});

test("figures and days", () => {
  expect(percentUp(38_900_00, 44_900_00)).toBe(15);
  expect(percentUp(100_000_00, 100_001_00)).toBe(1);
  expect(rounded(43_452_38, "COP")).toBe(43_452_00);
  expect(rounded(9_99, "USD")).toBe(9_99);
  expect(relativeDay("2027-01-01", "2026-12-31")).toBe("mañana");
  expect(relativeDay("2028-03-01", "2028-02-28")).toBe("en 2 días");
  expect(relativeDay("2026-12-20", "2026-12-23")).toBe("hace 3 días");
});

test("the weeks go from Monday to Sunday", () => {
  const w = weeksOf("2027-02-01");
  expect(w).toHaveLength(4);
  expect(w[0]![0]).toBe("2027-02-01");
  expect(weeksOf("2028-02-01").flat()).toContain("2028-02-29");
  expect(weeksOf("2027-08-01")[0]).toEqual(["2027-07-26", "2027-07-27", "2027-07-28", "2027-07-29", "2027-07-30", "2027-07-31", "2027-08-01"]);
  const december = weeksOf("2026-12-01").flat();
  expect([december[0], ...december.slice(-3)]).toEqual(["2026-11-30", "2027-01-01", "2027-01-02", "2027-01-03"]);
});
