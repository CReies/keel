import { useSyncExternalStore } from "react";

/** Preference of this device. Holds no financial data. */
export function createPreference<T extends string>(key: string, valid: readonly [T, ...T[]], apply: (v: T) => void) {
  const listeners = new Set<() => void>();
  const saved = localStorage.getItem(key) as T | null;
  let value: T = saved && valid.includes(saved) ? saved : valid[0];
  apply(value);
  const set = (v: T) => {
    value = v;
    localStorage.setItem(key, v);
    apply(v);
    listeners.forEach((f) => f());
  };
  const subscribe = (f: () => void) => {
    listeners.add(f);
    return () => listeners.delete(f);
  };
  return [() => useSyncExternalStore(subscribe, () => value), set, () => value] as const;
}

const root = document.documentElement;
export const THEMES = ["system", "light", "dark"] as const;
const PAPER = { light: "#edf2ec", dark: "#1c2f28" };

export const [useTheme, setTheme] = createPreference("keel-theme", THEMES, (t) => {
  root.dataset.theme = t;
  document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]').forEach((m) => {
    m.content = PAPER[t === "system" ? (m.media.includes("dark") ? "dark" : "light") : t];
  });
});

export const [useAmountVisibility, setAmountVisibility, readAmountVisibility] = createPreference("keel-amounts", ["visible", "hidden"], () => {});

const wide = matchMedia("(min-width: 1024px)");
/** The computer has its own layout, not a stretched version of the phone's. */
export const useWide = () =>
  useSyncExternalStore(
    (f) => {
      wide.addEventListener("change", f);
      return () => wide.removeEventListener("change", f);
    },
    () => wide.matches,
  );
