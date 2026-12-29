import type { Frame } from "../../../api/types/companion/Frame";
import { frameOf, type State } from "./pictures.ts";
import { HALF } from "./steps.ts";

/** In pixels each second, and in seconds. */
const WALKS = 58;
const SITS = 2.2;
const SLEEPS = 3;

/** What it shows of itself before it is added: it comes and goes, and between one and the other it sits and sleeps. */
export function strollAt(seconds: number, width: number): { x: number; direction: 1 | -1; frame: Frame } {
  const way = Math.max(width - 2 * HALF, 1);
  const walk = way / WALKS;
  const at = seconds % (2 * walk + SITS + SLEEPS);
  const seen = (state: State, clock: number) => frameOf({ state, clock, age: seconds, breathesFire: false, mood: "calm", isTalking: false, isStill: false });
  if (at < walk) return { x: HALF + at * WALKS, direction: 1, frame: seen("walk", at) };
  if (at < walk + SITS) return { x: HALF + way, direction: 1, frame: seen("sit", at - walk) };
  const back = at - walk - SITS;
  if (back < walk) return { x: HALF + way - back * WALKS, direction: -1, frame: seen("walk", back) };
  return { x: HALF, direction: -1, frame: seen("lie", back - walk) };
}
