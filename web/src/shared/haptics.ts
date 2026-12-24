/** What is done is also felt, on the phones that can. The browser ignores it everywhere else. */
export const tick = () => void navigator.vibrate?.(8);
export const done = () => void navigator.vibrate?.([12, 60, 22]);
