import { expect, test } from "vitest";
import { NO_BURST, swipeMove, wheelStep, type Burst, type Wheel } from "./gesture.ts";

/** The months moved by a series of turns of the wheel. */
function moves(turns: Partial<Wheel>[]) {
  let burst: Burst = NO_BURST;
  return turns
    .map((t, n) => {
      const step = wheelStep(burst, { dx: 0, dy: 100, mode: 0, ctrl: false, time: n * 16, ...t });
      burst = step.burst;
      return step.move;
    })
    .filter(Boolean);
}

test("down is the next month and up the previous one", () => {
  expect(moves([{}])).toEqual([1]);
  expect(moves([{ dy: -100 }])).toEqual([-1]);
  expect(moves([{ dy: 3, mode: 1 }])).toEqual([1]);
});

test("small turns add up, and a burst with inertia moves once", () => {
  expect(moves([{ dy: 15 }, { dy: 15 }])).toEqual([]);
  expect(moves([{ dy: 15 }, { dy: 15 }, { dy: 15 }, ...Array<Partial<Wheel>>(60).fill({ dy: 40 })])).toEqual([1]);
  expect(moves([{}, { dy: -2 }, {}])).toEqual([1]);
});

test("after a pause, or turning back, it moves again", () => {
  expect(moves([{ time: 0 }, { time: 500 }])).toEqual([1, 1]);
  expect(moves([{}, { dy: -100 }])).toEqual([1, -1]);
});

test("zooming and going sideways are left to the page", () => {
  const w = { dx: 0, dy: 100, mode: 0, ctrl: true, time: 0 };
  expect(wheelStep(NO_BURST, w)).toMatchObject({ move: 0, ours: false });
  expect(wheelStep(NO_BURST, { ...w, ctrl: false, dx: 200 })).toMatchObject({ move: 0, ours: false });
});

test("a finger moves it up, down and sideways, and a tap does not", () => {
  expect([swipeMove(0, -80), swipeMove(0, 80), swipeMove(-80, 10), swipeMove(80, 10)]).toEqual([1, -1, 1, -1]);
  expect(swipeMove(5, -12)).toBe(0);
});
