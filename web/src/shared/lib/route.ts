import { useSyncExternalStore } from "react";

const CHANGE = "keel-path";

/** With `stay`, the page changes something of itself and does not go back to the top. */
export function navigate(target: string, { replace = false, stay = false } = {}) {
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
