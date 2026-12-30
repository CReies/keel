import { useSyncExternalStore } from "react";

/** Where Keel is open. The files of the browser are only for one tab at a time. */
export type Place = "opening" | "here" | "elsewhere" | "failed";

let place: Place = "opening";
const listeners = new Set<() => void>();
export function setPlace(next: Place) {
  place = next;
  listeners.forEach((f) => f());
}

export const usePlace = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => place,
  );
