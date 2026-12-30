import { expect, test } from "vitest";
import { DOOR, doorAt, isNear } from "./den.ts";

const floor = { top: 700, right: 390 };

test("the door is over the icon, and whole next to an edge", () => {
  expect(doorAt({ left: 100, top: 200, right: 128, bottom: 228 }, floor)).toEqual({ x: 114, y: 214 });
  expect(doorAt({ left: 370, top: 4, right: 390, bottom: 24 }, floor)).toEqual({ x: 390 - DOOR / 2, y: DOOR / 2 });
});

test("without an icon in sight, it is in the corner, over the floor", () => {
  const corner = { x: 346, y: 656 };
  expect(doorAt(undefined, floor)).toEqual(corner);
  expect(doorAt({ left: 300, top: -80, right: 328, bottom: -52 }, floor)).toEqual(corner);
  expect(doorAt({ left: 0, top: 0, right: 0, bottom: 0 }, floor)).toEqual(corner);
});

test("it opens only from near", () => {
  expect(isNear({ x: 40, y: 0 }, { x: 0, y: 40 })).toBe(true);
  expect(isNear({ x: 60, y: 0 }, { x: 0, y: 60 })).toBe(false);
});
