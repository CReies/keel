import { useSyncExternalStore } from "react";

const CHANGE = "keel-path";

let hold: ((go: () => void) => boolean) | undefined;
/** Asks before going to another page. Whoever says yes keeps it here, and has how to go on. */
export function holdLeaving(asks: (go: () => void) => boolean) {
  hold = asks;
  return () => {
    if (hold === asks) hold = undefined;
  };
}

/** With `stay`, the page changes something of itself and does not go back to the top. */
export function navigate(target: string, { replace = false, stay = false, asked = false } = {}) {
  if (!replace && !stay && !asked && hold?.(() => navigate(target, { asked: true }))) return;
  history[replace ? "replaceState" : "pushState"](null, "", target);
  dispatchEvent(new Event(CHANGE));
  if (!replace && !stay) scrollTo(0, 0);
}

const subscribe = (f: () => void) => {
  addEventListener("popstate", f);
  addEventListener(CHANGE, f);
  return () => {
    removeEventListener("popstate", f);
    removeEventListener(CHANGE, f);
  };
};

export const usePath = () => useSyncExternalStore(subscribe, () => location.pathname);
export const useSearch = () => useSyncExternalStore(subscribe, () => location.search);
