/** Where the egg is: in one screen at a time, another one each day and each time it is found. */
const SCREENS = ["/", "/cuentas", "/tarjetas", "/inversiones", "/prestamos", "/cuotas", "/objetivos", "/presupuestos", "/programados", "/ajustes"];

/** The same number on every device for the same text. */
export function hash(text: string): number {
  let h = 0x811c9dc5;
  for (const c of text) h = Math.imul(h ^ c.charCodeAt(0), 0x01000193) >>> 0;
  h = Math.imul(h ^ (h >>> 15), 0x2c1b3c6d) >>> 0;
  return (h ^ (h >>> 13)) >>> 0;
}

/** The screens, from the first one where it hides to the last one where it would if it did not fit in the others. */
export const screensOn = (day: string, found: number): string[] =>
  SCREENS.map((path) => [hash(`${day} ${found} ${path}`), path] as const).sort((a, b) => a[0] - b[0]).map(([, path]) => path);

export type Box = { left: number; top: number; right: number; bottom: number };
/** What a finger needs. */
export const SPOT = 44;
const STEP = 14;

/** An empty place inside of `area`, always the same one for the same `seed`, or none. */
export function spotIn(area: Box, taken: Box[], seed: number): { left: number; top: number } | undefined {
  const free: { left: number; top: number }[] = [];
  for (let top = area.top; top + SPOT <= area.bottom; top += STEP) {
    const near = taken.filter((b) => b.bottom > top && b.top < top + SPOT);
    for (let left = area.left; left + SPOT <= area.right; left += STEP) if (!near.some((b) => b.right > left && b.left < left + SPOT)) free.push({ left, top });
  }
  return free[seed % free.length];
}
