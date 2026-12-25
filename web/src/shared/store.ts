import { useSyncExternalStore } from "react";
import { paletteOf } from "./look.ts";
import { THEMES, type Colors, type Mode, type Theme } from "./themes.ts";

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
export const MODES = ["system", "light", "dark"] as const;
let paper = { light: THEMES[0].light.paper, dark: THEMES[0].dark.paper };

/** The bar of the browser, in the color of the background. */
function paintBar(mode: (typeof MODES)[number]) {
  document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]').forEach((m) => {
    m.content = paper[mode === "system" ? (m.media.includes("dark") ? "dark" : "light") : mode];
  });
}

/** By day or by night. It is of this device, and not of the person. */
export const [useMode, setMode, readMode] = createPreference("keel-theme", MODES, (m) => {
  root.dataset.theme = m;
  paintBar(m);
});

export function paintPaper(theme: Theme, colors: Colors) {
  paper = { light: paletteOf(theme, colors, "light").paper, dark: paletteOf(theme, colors, "dark").paper };
  paintBar(readMode());
}

export const [useAmountVisibility, setAmountVisibility, readAmountVisibility] = createPreference("keel-amounts", ["visible", "hidden"], () => {});

/** What moves in the background, and what greets when Keel opens. Of this device. */
export const [useEffects, setEffects, readEffects] = createPreference("keel-effects", ["on", "off"], (v) => {
  root.dataset.effects = v;
});

function useMedia(q: MediaQueryList) {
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

const night = matchMedia("(prefers-color-scheme: dark)");
/** The one on screen, whether chosen or of the device. */
export function useShownMode(): Mode {
  const mode = useMode();
  const dark = useMedia(night);
  return mode === "system" ? (dark ? "dark" : "light") : mode;
}

const wide = matchMedia("(min-width: 1024px)");
/** The computer has its own layout, not a stretched version of the phone's. */
export const useWide = () => useMedia(wide);
