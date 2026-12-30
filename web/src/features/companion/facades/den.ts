import { createPreference } from "../../../shared/lib/device/preference.ts";
import type { Point } from "../model/den.ts";
import { setOut } from "./company.ts";

/** Whether they already know how to put it away, on this device. */
export const [, setKnowsDoor, knowsDoor] = createPreference("keel-companion-door", ["new", "known"], () => {});

/** Whoever draws it, that goes with a finger that began on its icon. */
export type Taker = { hold: (at: Point) => void; letGo: (at: Point) => void };
let taker: Taker | undefined;
let finger: Point | undefined;

/** Takes it out of its icon. It may still be on its way: then it appears where the finger is by then. */
export function carry(at: Point) {
  finger = at;
  if (taker) taker.hold(at);
  else setOut("out");
}
export function letGo() {
  const at = finger;
  finger = undefined;
  if (at) taker?.letGo(at);
}
export function takeCare(of: Taker) {
  taker = of;
  if (finger) of.hold(finger);
  return () => void (taker === of && (taker = undefined));
}
