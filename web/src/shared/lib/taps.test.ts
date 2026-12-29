import { expect, test } from "vitest";
import { countTaps } from "./taps.ts";

test("only a run of quick taps counts, and then it starts over", () => {
  const tap = countTaps(3);
  expect([0, 300, 600, 900, 1200].map(tap)).toEqual([false, false, true, false, false]);
  // The run was cut before the third one.
  expect([5000, 5300, 6100, 6400, 6700].map(tap)).toEqual([false, false, false, false, true]);
});
