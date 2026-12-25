/** What is done is also felt, on the phones that can, and each theme has its touch. The browser ignores it everywhere else. */
const FEEL: Record<string, { tick: number; done: number | number[] }> = {
  calm: { tick: 8, done: [12, 60, 22] },
  bouncy: { tick: 5, done: [6, 80, 10, 80, 14] },
  dry: { tick: 12, done: 24 },
  spark: { tick: 6, done: [8, 30, 8, 30, 20] },
  smooth: { tick: 6, done: [16, 40, 10] },
};
const feel = () => FEEL[document.documentElement.dataset.feel ?? "calm"]!;
export const tick = () => void navigator.vibrate?.(feel().tick);
export const done = () => void navigator.vibrate?.(feel().done);
