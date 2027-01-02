import { useSyncExternalStore } from "react";

const KEY = "keel-alone";
const listeners = new Set<() => void>();

/** The person prefers to go on without an account: it is not offered again when opening Keel. */
export function goOnAlone() {
  localStorage.setItem(KEY, "yes");
  listeners.forEach((f) => f());
}

export const useIsAlone = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => localStorage.getItem(KEY) !== null,
  );
