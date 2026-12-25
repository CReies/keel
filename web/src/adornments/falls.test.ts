import { expect, test } from "vitest";
import { DRAWINGS, SHAPES } from "./drawings.ts";
import { countOf, flakeAt, seedsOf } from "./falls.ts";

const [WIDTH, HEIGHT] = [390, 844];

test.each(Object.entries(DRAWINGS))("%s: what goes by never leaves the screen for good, however long it takes", (_, { falls }) => {
  const count = countOf(falls, WIDTH, HEIGHT);
  expect(count).toBe(falls.count);
  for (const [i, seeds] of seedsOf(count).entries())
    for (const seconds of [0, 1, 59.5, 3_600, 90_000]) {
      const f = flakeAt(falls, i, seeds, seconds, WIDTH, HEIGHT);
      expect(f.x).toBeGreaterThanOrEqual(-28);
      expect(f.x).toBeLessThanOrEqual(WIDTH + 28);
      expect(f.y).toBeGreaterThanOrEqual(-28);
      expect(f.y).toBeLessThanOrEqual(HEIGHT + 28);
      expect(f.scale).toBeGreaterThan(0);
      expect(SHAPES[f.shape]).toBeDefined();
    }
});

test("a big screen has more, up to a limit, and those that were stay where they were", () => {
  const { falls } = DRAWINGS.winter;
  expect(countOf(falls, 1440, 900)).toBe(110);
  expect(seedsOf(110).slice(0, 46)).toEqual(seedsOf(46));
});
