import { expect, test } from "vitest";
import { screensOn, SPOT, spotIn, type Box } from "./hiding.ts";

const area: Box = { left: 0, top: 0, right: 390, bottom: 700 };

test("it moves each day and each time it is found, and it is in the same screen on every device", () => {
  expect(screensOn("2027-01-02", 1)).toEqual(screensOn("2027-01-02", 1));
  const firsts = (list: string[][]) => new Set(list.map(([first]) => first));
  const days = Array.from({ length: 28 }, (_, i) => `2027-02-${String(i + 1).padStart(2, "0")}`);
  expect(firsts(days.map((d) => screensOn(d, 0))).size).toBeGreaterThan(6);
  expect(new Set(days.map((d) => firsts([0, 1, 2, 3, 4].map((n) => screensOn(d, n))).size)).has(1)).toBe(false);
});

test("it is never over anything", () => {
  const taken = [{ left: 0, top: 0, right: 390, bottom: 300 }, { left: 0, top: 300, right: 200, bottom: 600 }];
  for (let seed = 0; seed < 200; seed++) {
    const { left, top } = spotIn(area, taken, seed)!;
    expect(left >= 0 && left + SPOT <= 390 && top + SPOT <= 700).toBe(true);
    expect(taken.some((b) => b.right > left && b.left < left + SPOT && b.bottom > top && b.top < top + SPOT)).toBe(false);
  }
});

test("without room, it is not there", () => expect(spotIn(area, [area], 3)).toBeUndefined());
