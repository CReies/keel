import { expect, test } from "vitest";
import type { Companion } from "../../../api/types/companion/Companion";
import { FRAMES, WIDTH } from "./companions.ts";
import { aboutOf, cellOf, friendOf, FRIENDS } from "./friends.ts";
import { addRim } from "./rim.ts";
import { strollAt } from "./stroll.ts";
import { HALF } from "./steps.ts";

const PLUM: Companion = {
  id: "own-plum", name: "Plum", version: "1.0.0", author: "Alice", description: "Dragon", says: ["Grrr", "Fire!"], pace: "runs", gives: "fire",
  frames: ["walk0", "walk1", "sit0", "sleep0"], cells: [0, 1, 0, 1, 0, 1, 2, 2, 2, 2, 2, 3, 3, 1, 1, 1, 2, 2, 0], picture: "",
};

test("each drawing is in the picture of whoever it is of", () => {
  expect(cellOf("sleep1", friendOf(PLUM))).toEqual({ column: 3, row: 0, columns: 4, rows: 1 });
  expect(cellOf("roar", FRIENDS[5]!)).toEqual({ column: 18, row: 5, columns: 19, rows: 7 });
  expect(FRAMES.map((f) => cellOf(f, friendOf(PLUM)).column)).toEqual(PLUM.cells);
});

test("says how it is in a line", () => {
  expect(aboutOf(PLUM)).toBe("Dragon. Contesta «Grrr» y suelta fuego.");
  expect(aboutOf({ ...PLUM, description: "¿Quién es?", gives: "hearts" })).toBe("¿Quién es? Contesta «Grrr» y suelta corazones.");
  expect(aboutOf({ ...PLUM, description: "" })).toBe("Contesta «Grrr» y suelta fuego.");
});

test("it comes and goes without leaving its box", () => {
  const seen = new Set<string>();
  for (let t = 0; t < 60; t += 0.04) {
    const { x, frame } = strollAt(t, 300);
    expect(x >= HALF && x <= 300 - HALF).toBe(true);
    seen.add(frame.replace(/\d/, ""));
  }
  expect([...seen].sort()).toEqual(["blink", "sit", "sleep", "walk"]);
  // Not even in one where it hardly fits.
  expect(strollAt(3, 40).x).toBeLessThanOrEqual(HALF + 1);
});

test("the edge goes around each drawing and does not touch the next one", () => {
  const width = WIDTH * 2;
  const pixels = new Uint8ClampedArray(width * 3 * 4);
  const at = (x: number, y: number) => (y * width + x) * 4;
  const fill = (x: number, y: number) => pixels.set([9, 9, 9, 255], at(x, y));
  fill(5, 1);
  fill(WIDTH - 1, 1);
  addRim(pixels, width);
  const seen = (x: number, y: number) => [...pixels.slice(at(x, y), at(x, y) + 4)];
  const [mine, edge, nothing] = [[9, 9, 9, 255], [0xef, 0xe9, 0xda, 255], [0, 0, 0, 0]];
  expect([seen(5, 1), seen(4, 1), seen(6, 1), seen(5, 0), seen(5, 2)]).toEqual([mine, edge, edge, edge, edge]);
  expect([seen(4, 0), seen(3, 1), seen(WIDTH - 2, 1), seen(WIDTH, 1)]).toEqual([nothing, nothing, edge, nothing]);
});
