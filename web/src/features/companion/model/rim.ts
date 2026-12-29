import { WIDTH } from "./companions.ts";

type Color = readonly [red: number, green: number, blue: number];
/** The same one that those of Keel have. `RIMS` of `scripts/companion-art.ts`. */
export const PALE: Color = [0xef, 0xe9, 0xda];

/** Draws an edge around what there is, for a dark page. Each drawing has its own: it does not touch the next one. */
export function addRim(pixels: Uint8ClampedArray, width: number, [red, green, blue]: Color = PALE) {
  const isFull = Array.from({ length: pixels.length / 4 }, (_, i) => pixels[i * 4 + 3]! > 127);
  isFull.forEach((full, i) => {
    if (full) return;
    const column = (i % width) % WIDTH;
    const touches = isFull[i - width] || isFull[i + width] || (column > 0 && isFull[i - 1]) || (column < WIDTH - 1 && isFull[i + 1]);
    if (touches) pixels.set([red, green, blue, 255], i * 4);
  });
}
