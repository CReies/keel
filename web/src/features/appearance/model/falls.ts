import type { Falls } from "./drawings.ts";

/** The app does the same in `Adornments.kt`. */
export type Flake = { shape: string; tone: 0 | 1; x: number; y: number; scale: number; turn: number };

const PHONE = 390 * 844;
const MOST = 110;
/** What goes in on one side has left the other. */
const MARGIN = 28;

export const countOf = (f: Falls, width: number, height: number) => Math.min(MOST, Math.round((f.count * width * height) / PHONE));

/** Always the same: nothing jumps when the size changes or when it starts again. */
export function seedsOf(count: number): number[][] {
  let seed = 7;
  const next = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
  return Array.from({ length: count }, () => Array.from({ length: 6 }, next));
}

const between = ([a, b]: [number, number], part: number) => a + (b - a) * part;
const around = (v: number, size: number) => ((v % size) + size) % size;

/** Where one of them is after some seconds. */
export function flakeAt(f: Falls, i: number, seeds: number[], seconds: number, width: number, height: number): Flake {
  const [r1, r2, r3, r4, r5, r6] = seeds as [number, number, number, number, number, number];
  const shape = f.shapes[i % f.shapes.length]!;
  const wave = seconds * (0.6 + 0.5 * r4) + r6 * 2 * Math.PI;
  return {
    shape,
    tone: i % 2 ? 1 : 0,
    x: around(r1 * (width + 2 * MARGIN) + between(f.wind, r5) * seconds + f.sway[0] * Math.sin(wave), width + 2 * MARGIN) - MARGIN,
    y: around(r2 * (height + 2 * MARGIN) + between(f.speed, r4) * seconds + f.sway[1] * Math.cos(wave), height + 2 * MARGIN) - MARGIN,
    scale: between(f.size[shape]!, r3),
    turn: (r6 - 0.5) * 2 * f.tilt + (r5 - 0.5) * 2 * f.spin * seconds,
  };
}
