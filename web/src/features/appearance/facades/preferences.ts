import { useMedia } from "../../../shared/lib/device/media.ts";
import { createPreference } from "../../../shared/lib/device/preference.ts";
import { paletteOf } from "../model/look.ts";
import { THEMES, type Colors, type Mode, type Theme } from "../model/themes.ts";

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

/** What moves in the background, and what greets when Keel opens. Of this device. */
export const [useEffects, setEffects, readEffects] = createPreference("keel-effects", ["on", "off"], (v) => {
  root.dataset.effects = v;
});

const night = matchMedia("(prefers-color-scheme: dark)");
/** The one on screen, whether chosen or of the device. */
export function useShownMode(): Mode {
  const mode = useMode();
  const dark = useMedia(night);
  return mode === "system" ? (dark ? "dark" : "light") : mode;
}
