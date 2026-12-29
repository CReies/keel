import { WIDE, type Place } from "./world.ts";

/** How it goes through the air and what it steps on. */
const GRAVITY = 1500;
export const HALF = WIDE / 2;
export type Flight = { vx: number; vy: number };

export const between = (n: number, low: number, high: number) => Math.min(Math.max(n, low), Math.max(low, high));
/** With both feet on it. */
export const within = (p: Place, x: number) => (p.right - p.left < WIDE ? (p.left + p.right) / 2 : between(x, p.left + HALF, p.right - HALF));

/** To rise a little over the highest of the two and come down there. */
export function arc(x: number, y: number, toX: number, toY: number): Flight {
  const peak = Math.min(y, toY) - 34;
  const up = Math.sqrt(2 * GRAVITY * (y - peak));
  const time = up / GRAVITY + Math.sqrt((2 * (toY - peak)) / GRAVITY);
  return { vx: (toX - x) / time, vy: -up };
}

/** Where it is after that time. It bounces on the sides of the screen. */
export function fly({ x, y }: { x: number; y: number }, flight: Flight, floor: Place, seconds: number) {
  flight.vy += GRAVITY * seconds;
  const next = x + flight.vx * seconds;
  const inside = within(floor, next);
  if (inside !== next) flight.vx *= -0.4;
  return { x: inside, y: y + flight.vy * seconds };
}

export const highest = (places: (Place | undefined)[], x: number, isThere: (top: number) => boolean) =>
  places.filter((p) => p !== undefined && isThere(p.top) && x > p.left && x < p.right).sort((a, b) => a!.top - b!.top)[0];
