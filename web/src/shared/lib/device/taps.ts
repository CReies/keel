const PAUSE = 700;

/** Says when something was tapped `needed` times in a row, and starts over. `now` in milliseconds. */
export function countTaps(needed: number) {
  let count = 0;
  let last = -Infinity;
  return (now: number) => {
    count = now - last < PAUSE ? count + 1 : 1;
    last = now;
    if (count < needed) return false;
    count = 0;
    return true;
  };
}
