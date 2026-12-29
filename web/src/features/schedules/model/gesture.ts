/** `1` is the next month and `-1` the previous one. */
export type Move = -1 | 0 | 1;

/** Where a burst of the wheel stands: what it has added up, when, and whether it already moved the month. */
export type Burst = { sum: number; at: number; moved: Move };
export const NO_BURST: Burst = { sum: 0, at: -Infinity, moved: 0 };

export type Wheel = { dx: number; dy: number; mode: number; ctrl: boolean; time: number };

/** How far the wheel or the finger has to go to change the month. */
const STEP = 40;
/** A burst ends after this long without the wheel. */
const PAUSE = 200;
/** Some browsers count in lines, not in pixels. */
const LINE = 16;
/** Less than this backwards is the jitter of a trackpad coming to rest. */
const JITTER = 10;

/**
 * One burst, one month: once it moved, the rest of it is ignored, with its inertia. Turning back starts another.
 * `ours` is false for what is left to the page: zooming and going sideways.
 */
export function wheelStep(burst: Burst, w: Wheel): { burst: Burst; move: Move; ours: boolean } {
  if (w.ctrl || w.dy === 0 || Math.abs(w.dx) > Math.abs(w.dy)) return { burst, move: 0, ours: false };
  const delta = w.mode === 0 ? w.dy : w.dy * LINE;
  const back = burst.moved !== 0 && Math.sign(delta) === -burst.moved && Math.abs(delta) >= JITTER;
  const same = w.time - burst.at < PAUSE && !back;
  if (same && burst.moved) return { burst: { ...burst, at: w.time }, move: 0, ours: true };
  const sum = (same ? burst.sum : 0) + delta;
  if (Math.abs(sum) < STEP) return { burst: { sum, at: w.time, moved: 0 }, move: 0, ours: true };
  const move = sum > 0 ? 1 : -1;
  return { burst: { sum: 0, at: w.time, moved: move }, move, ours: true };
}

/** What a finger asks for, from where it started: up or to the left is the next month. */
export function swipeMove(dx: number, dy: number): Move {
  const far = Math.abs(dx) > Math.abs(dy) ? dx : dy;
  if (Math.abs(far) < STEP) return 0;
  return far < 0 ? 1 : -1;
}
