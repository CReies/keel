import { useSyncExternalStore } from "react";

export function useMedia(q: MediaQueryList) {
  return useSyncExternalStore(
    (f) => {
      q.addEventListener("change", f);
      return () => q.removeEventListener("change", f);
    },
    () => q.matches,
  );
}

const still = matchMedia("(prefers-reduced-motion: reduce)");
/** Whether whoever uses the device asked it for less motion: then nothing moves, whatever is chosen here. */
export const useStill = () => useMedia(still);

const wide = matchMedia("(min-width: 1024px)");
/** The computer has its own layout, not a stretched version of the phone's. */
export const useWide = () => useMedia(wide);
