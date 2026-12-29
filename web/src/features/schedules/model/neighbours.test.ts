import { expect, test } from "vitest";
import type { Entry } from "./month.ts";
import { shownEntries } from "./neighbours.ts";

const on = (date: string) => ({ key: date, date }) as Entry;
const dates = (list: Entry[]) => list.map((e) => e.date);

test("the days beside the month are seen but are not of the month", () => {
  const before = [on("2026-11-29"), on("2026-11-30")];
  const after = [on("2027-01-03"), on("2027-01-04")];
  const { own, visible } = shownEntries("2026-12-01", [on("2026-12-31")], before, after);
  expect(dates(own)).toEqual(["2026-12-31"]);
  expect(dates(visible)).toEqual(["2026-12-31", "2026-11-30", "2027-01-03"]);
});

test("what belongs to another month, while the asked one arrives, is not counted", () => {
  expect(shownEntries("2027-01-01", [on("2026-12-31")], [], []).own).toEqual([]);
});
