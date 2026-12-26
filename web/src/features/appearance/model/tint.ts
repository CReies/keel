import type { Colors, Mode, Palette, Suggestion } from "../../../shared/themes.ts";

/**
 * The colors a person chooses for a theme, made to be readable in each mode. The app does the same in `Tint.kt`:
 * both are checked against `themes/vectors.json`.
 */
type Lch = readonly [lightness: number, chroma: number, hue: number];
type Rgb = readonly [number, number, number];

const toLinear = (v: number) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4);
const toGamma = (v: number) => (v <= 0.0031308 ? v * 12.92 : 1.055 * v ** (1 / 2.4) - 0.055);
const linearOf = (hex: string): Rgb => [toLinear(parseInt(hex.slice(1, 3), 16) / 255), toLinear(parseInt(hex.slice(3, 5), 16) / 255), toLinear(parseInt(hex.slice(5, 7), 16) / 255)];
const clamp = (v: number, min: number, max: number) => Math.min(max, Math.max(min, v));

export const isHex = (text: string) => /^#[0-9a-f]{6}$/.test(text);

/** OKLCH: the same lightness looks the same in any hue. */
export function lchOf(hex: string): Lch {
  const [r, g, b] = linearOf(hex);
  const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
  const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
  const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
  const a = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s;
  const y = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s;
  const hue = (Math.atan2(y, a) * 180) / Math.PI;
  return [0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s, Math.sqrt(a * a + y * y), hue < 0 ? hue + 360 : hue];
}

function rgbOf([lightness, chroma, hue]: Lch): Rgb {
  const a = chroma * Math.cos((hue * Math.PI) / 180);
  const y = chroma * Math.sin((hue * Math.PI) / 180);
  const l = (lightness + 0.3963377774 * a + 0.2158037573 * y) ** 3;
  const m = (lightness - 0.1055613458 * a - 0.0638541728 * y) ** 3;
  const s = (lightness - 0.0894841775 * a - 1.291485548 * y) ** 3;
  return [
    4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
    -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
  ];
}

const fits = (c: Rgb) => c.every((v) => v > -0.0005 && v < 1.0005);

/** With less chroma if the screen cannot show it: the hue and the lightness stay. */
export function hexOf([lightness, chroma, hue]: Lch): string {
  const l = clamp(lightness, 0, 1);
  let c = rgbOf([l, chroma, hue]);
  if (!fits(c)) {
    let low = 0;
    let high = chroma;
    for (let i = 0; i < 16; i++) {
      const middle = (low + high) / 2;
      if (fits(rgbOf([l, middle, hue]))) low = middle;
      else high = middle;
    }
    c = rgbOf([l, low, hue]);
  }
  return `#${c.map((v) => Math.floor(toGamma(clamp(v, 0, 1)) * 255 + 0.5).toString(16).padStart(2, "0")).join("")}`;
}

function luminance(hex: string) {
  const [r, g, b] = linearOf(hex);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** Of WCAG, from 1 to 21. */
export function contrast(a: string, b: string) {
  const [x, y] = [luminance(a), luminance(b)];
  return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
}

const STEP = 0.005;
export const TEXT = 4.5;
export const MARK = 3;

/** The same color, darker by day and lighter by night until it is read on all of them. */
export function readable(hex: string, on: string[], least: number, mode: Mode): string {
  const enough = (c: string) => on.every((b) => contrast(c, b) >= least);
  if (enough(hex)) return hex;
  const [lightness, chroma, hue] = lchOf(hex);
  for (let i = 1; i <= 200; i++) {
    const l = mode === "light" ? lightness - i * STEP : lightness + i * STEP;
    const c = hexOf([l, chroma, hue]);
    if (enough(c)) return c;
    if (l <= 0 || l >= 1) break;
  }
  return mode === "light" ? "#000000" : "#ffffff";
}

/** How light the background may be. Outside of these, a text would not be read, or it would no longer be day or night. */
const PAPER = { light: { min: 0.935, max: 1, chroma: 0.04 }, dark: { min: 0, max: 0.29, chroma: 0.05 } };
/** What goes on the background, and how light it is by night at least: it has to be told apart from black. */
const SURFACES = { sheet: 0.18, track: 0.25, rule: 0.34, soft: 0.26 };

function withPaper(base: Palette, chosen: string, mode: Mode): Palette {
  const room = PAPER[mode];
  const [lightness, chroma, hue] = lchOf(chosen);
  const from = lchOf(base.paper);
  const l = clamp(lightness, room.min, room.max);
  const c = Math.min(chroma, room.chroma);
  const paper = hexOf([l, c, hue]);
  /** More color in the background, more in the rest; but the texts stay almost neutral. */
  const strength = c / Math.max(from[1], 0.001);
  const moved = (hex: string, most: number) => {
    const [x, y] = lchOf(hex);
    return hexOf([x, y * Math.min(strength, most), hue]);
  };
  const p = { ...base, paper };
  for (const k of ["sheet", "track", "rule"] as const) {
    const [x, y] = lchOf(base[k]);
    // On a gray theme there is no color to make stronger: it takes the one of the background.
    p[k] = hexOf([Math.max(l + x - from[0], mode === "dark" ? SURFACES[k] : 0), from[1] < 0.002 ? c : y * Math.min(strength, 2), hue]);
  }
  p.soft = base.soft.map((s) => {
    const [x, y, own] = lchOf(s);
    return hexOf([Math.max(l + x - from[0], mode === "dark" ? SURFACES.soft : 0), y, own]);
  });
  p.ink = moved(base.ink, 1);
  p.line = readable(moved(base.line, 1), [p.paper, p.sheet, ...p.soft, p.track], MARK, mode);
  p.border = readable(moved(base.border, 1.5), [p.paper, p.sheet], MARK, mode);
  const pages = [p.paper, p.sheet, ...p.soft];
  const everywhere = [...pages, p.track];
  p.muted = readable(moved(base.muted, 1.5), everywhere, TEXT, mode);
  p.alert = readable(base.alert, everywhere, TEXT, mode);
  p.inflow = readable(base.inflow, everywhere, TEXT, mode);
  p.bar = readable(base.bar, everywhere, MARK, mode);
  p.income = readable(base.income, pages, MARK, mode);
  p.spend = readable(base.spend, pages, MARK, mode);
  p.hues = base.hues.map((h) => readable(h, pages, MARK, mode));
  // Titles are written with them.
  p.tubes = base.tubes.map((t) => readable(t, everywhere, TEXT, mode));
  return p;
}

const pick = (value: string | undefined, list: readonly Suggestion[], mode: Mode) => {
  if (!value) return undefined;
  if (isHex(value)) return value;
  // One that this version does not know: the one of the theme.
  return list.find((s) => s.id === value)?.[mode];
};

/** The palette of a theme with the colors chosen for it. Without any, it is the one of the theme. */
export function tint(base: Palette, colors: Colors, suggestions: Record<keyof Colors, readonly Suggestion[]>, mode: Mode): Palette {
  const paper = pick(colors.paper, suggestions.paper, mode);
  const accent = pick(colors.accent, suggestions.accent, mode);
  const chart = pick(colors.chart, suggestions.chart, mode);
  if (!paper && !accent && !chart) return base;
  const p = paper ? withPaper(base, paper, mode) : { ...base };
  const everywhere = [p.paper, p.sheet, ...p.soft, p.track];
  if (accent || paper) {
    p.accent = readable(accent ?? base.accent, everywhere, TEXT, mode);
    const textOn = (own: string, on: string) => [own, "#ffffff", "#101614"].reduce((best, t) => (contrast(t, on) > contrast(best, on) ? t : best));
    if (accent || contrast(base.onAccent, p.accent) < TEXT) p.onAccent = textOn(base.onAccent, p.accent);
    // The buttons have the accent or, if the theme makes them softer, its hue.
    if (base.fill === base.accent) [p.fill, p.onFill] = [p.accent, p.onAccent];
    else if (accent) {
      const [lightness, chroma] = lchOf(base.fill);
      const [, own, hue] = lchOf(p.accent);
      p.fill = hexOf([lightness, Math.min(chroma, own), hue]);
      if (contrast(base.onFill, p.fill) < TEXT) p.onFill = textOn(base.onFill, p.fill);
    }
    p.hues = p.hues.map((h, i) => (base.hues[i] === base.accent ? p.accent : h));
    p.tubes = p.tubes.map((t, i) => (base.tubes[i] === base.accent ? p.accent : t));
  }
  if (chart) p.bar = p.line = readable(chart, everywhere, MARK, mode);
  return p;
}

const mix = (a: string, b: string, part: number) =>
  `#${[1, 3, 5].map((i) => Math.floor(parseInt(a.slice(i, i + 2), 16) * (1 - part) + parseInt(b.slice(i, i + 2), 16) * part + 0.5).toString(16).padStart(2, "0")).join("")}`;

/** What passes behind a text, as close to the background as it takes to read everything over it. */
export function behind(p: Palette, color: string): string {
  const texts = [p.ink, p.muted, p.accent, p.alert, p.inflow, ...p.tubes];
  const marks = [p.bar, p.line, p.income, p.spend, ...p.hues];
  for (let i = 20; i > 0; i--) {
    const c = mix(p.paper, color, i / 20);
    if (texts.every((t) => contrast(t, c) >= TEXT) && marks.every((m) => contrast(m, c) >= MARK)) return c;
  }
  return p.paper;
}

/** What was chosen could not be used as it is in this mode. A suggestion already has one for each. */
export function wasAdjusted(chosen: string | undefined, used: string) {
  if (!chosen || !isHex(chosen)) return false;
  return distance(chosen, used) > 0.02;
}

function distance(a: string, b: string) {
  const [x, y] = [lchOf(a), lchOf(b)];
  const at = ([l, c, h]: Lch) => [l, c * Math.cos((h * Math.PI) / 180), c * Math.sin((h * Math.PI) / 180)] as const;
  const [p, q] = [at(x), at(y)];
  return Math.hypot(p[0] - q[0], p[1] - q[1], p[2] - q[2]);
}

/** Red enough to be taken for an alert, however dark or light it is. */
export function looksLikeAlert(p: Palette) {
  const [a, b] = [lchOf(p.accent), lchOf(p.alert)];
  const turn = Math.abs(a[2] - b[2]);
  return Math.min(turn, 360 - turn) < 20 && a[1] > b[1] / 2;
}
