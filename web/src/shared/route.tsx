import { useSyncExternalStore, type ComponentProps } from "react";

const CHANGE = "keel-path";

export function navigate(target: string, { replace = false } = {}) {
  history[replace ? "replaceState" : "pushState"](null, "", target);
  dispatchEvent(new Event(CHANGE));
  if (!replace) scrollTo(0, 0);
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

export function Link({ href, onClick, ...rest }: ComponentProps<"a"> & { href: string }) {
  return (
    <a
      href={href}
      {...rest}
      onClick={(e) => {
        onClick?.(e);
        if (e.defaultPrevented || e.button || e.ctrlKey || e.metaKey || e.shiftKey || e.altKey) return;
        e.preventDefault();
        navigate(href);
      }}
    />
  );
}
