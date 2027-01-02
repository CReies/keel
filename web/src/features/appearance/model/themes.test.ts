import { describe, expect, test } from "vitest";
import { files, written } from "../../../../scripts/themes.ts";
import { paletteOf } from "./look.ts";
import { SCENE_COLORS, SEASONS, SUGGESTIONS, THEMES, type Colors, type Mode, type Palette, type SceneId, type SeasonId, type Theme } from "./themes.ts";
import { behind, contrast, hexOf, isHex, lchOf, looksLikeAlert, MARK, mix, TEXT, wasAdjusted } from "./tint.ts";

const MODES: Mode[] = ["light", "dark"];

/** What does not reach its minimum, with the pair that fails. */
function failures(p: Palette): string[] {
  const pages = { paper: p.paper, sheet: p.sheet, ...Object.fromEntries(p.soft.map((c, i) => [`soft ${i}`, c])) };
  const bad: string[] = [];
  const check = (name: string, a: string, on: string, b: string, least: number) => {
    const c = contrast(a, b);
    if (c < least) bad.push(`${name} ${a} on ${on} ${b}: ${c.toFixed(2)}`);
  };
  for (const [on, c] of Object.entries({ ...pages, track: p.track })) {
    for (const k of ["ink", "muted", "accent", "alert", "inflow"] as const) check(k, p[k], on, c, TEXT);
    for (const k of ["bar", "line"] as const) check(k, p[k], on, c, MARK);
    p.tubes.forEach((t, i) => check(`tube ${i}`, t, on, c, TEXT));
  }
  for (const [on, c] of Object.entries(pages)) {
    for (const k of ["income", "spend"] as const) check(k, p[k], on, c, MARK);
    p.hues.forEach((h, i) => check(`hue ${i}`, h, on, c, MARK));
  }
  for (const s of ["paper", "sheet"] as const) check("border", p.border, s, p[s], MARK);
  check("onAccent", p.onAccent, "accent", p.accent, TEXT);
  check("onFill", p.onFill, "fill", p.fill, TEXT);
  // The chosen option and the notices are written the other way around.
  check("paper", p.paper, "ink", p.ink, TEXT);
  // The button that connects the devices goes from one color to the other.
  for (const part of [0.25, 0.5, 0.75]) check("paper", p.paper, `${part} of connect`, mix(p.inflow, p.accent, part), TEXT);
  return bad;
}

test("what is written comes from themes/", () => {
  for (const [path, text] of Object.entries(files())) expect(written(path), `${path}: run pnpm themes`).toBe(text);
});

const CHANGING = THEMES.find((t) => t.season)!;
/** Each theme, and the one that changes in each season. */
const ALL: (Theme & { called: string })[] = [
  ...THEMES.filter((t) => !t.season).map((t) => ({ ...t, called: t.id })),
  ...(Object.keys(SEASONS) as SeasonId[]).map((season) => ({ ...CHANGING, ...SEASONS[season], season, called: `${CHANGING.id} in ${season}` })),
];
/** With what passes behind the texts, what is not read over it. */
const failuresOver = (p: Palette, flakes: string[]) => flakes.flatMap((flake) => failures({ ...p, paper: flake, sheet: flake, soft: [], border: "#000000", track: flake }).filter((f) => !/^(border|paper)/.test(f)));

describe.each(ALL)("$called", (theme) => {
  test.each(MODES)("is read by itself and with everything that is suggested, %s", (mode) => {
    const some = (part: keyof Colors) => [undefined, ...SUGGESTIONS[part].map((s) => s.id)];
    for (const accent of some("accent"))
      for (const paper of some("paper"))
        for (const chart of some("chart")) {
          const colors = Object.fromEntries(Object.entries({ accent, paper, chart }).filter(([, v]) => v)) as Colors;
          const p = paletteOf(theme, colors, mode);
          expect(failures(p), JSON.stringify(colors)).toEqual([]);
          expect(failuresOver(p, theme.adornments[mode].soft.map((c) => behind(p, c))), JSON.stringify(colors)).toEqual([]);
        }
  });

  test.each(MODES)("is read with any color, %s", (mode) => {
    function checkPair(l: number, c: number, h: number) {
      const any = hexOf([l, c, h]);
      const other = hexOf([1 - l, c, (h + 140) % 360]);
      for (const colors of [{ paper: any }, { paper: any, accent: other, chart: any }]) expect(failures(paletteOf(theme, colors, mode)), JSON.stringify(colors)).toEqual([]);
    }
    for (let l = 0; l <= 1; l += 0.125)
      for (const c of [0, 0.05, 0.15, 0.3])
        for (let h = 0; h < 360; h += 20) checkPair(l, c, h);
  });

  // By day they are over the track, that is already checked. The same numbers are in `month.css` and `MonthGrid.kt`.
  test("the days beside the month are read by night, with any color", () => {
    for (let l = 0; l <= 1; l += 0.125)
      for (let h = 0; h < 360; h += 20) {
        const p = paletteOf(theme, { paper: hexOf([l, 0.15, h]) }, "dark");
        const shade = mix(p.paper, "#000000", 0.28);
        for (const day of [shade, p.paper]) expect(contrast(mix(day, p.muted, 0.8), day)).toBeGreaterThanOrEqual(TEXT);
        expect(contrast(p.alert, shade)).toBeGreaterThanOrEqual(TEXT);
      }
  });

  test.each(MODES)("what goes by behind the texts is seen, %s", (mode) => {
    const flakes = theme.adornments[mode].soft.map((c) => behind(theme[mode], c));
    for (const c of flakes) expect(c).not.toBe(theme[mode].paper);
  });

  test.each(MODES)("income, spending and alerts stay apart, %s", (mode) => {
    // In dots, the income is only an outline: it does not depend on the color.
    if (theme.style.chart.kind === "dots") return;
    // Each one also has its name next to it. As seen with each kind of color blindness: Machado and others, 2009, at full strength.
    const seen: Record<string, number[][]> = {
      all: [[1, 0, 0], [0, 1, 0], [0, 0, 1]],
      protanopia: [[0.152286, 1.052583, -0.204868], [0.114503, 0.786281, 0.099216], [-0.003882, -0.048116, 1.051998]],
      deuteranopia: [[0.367322, 0.860646, -0.227968], [0.280085, 0.672501, 0.047413], [-0.01182, 0.04294, 0.968881]],
      tritanopia: [[1.255528, -0.076749, -0.178779], [-0.078411, 0.930809, 0.147602], [0.004733, 0.691367, 0.3039]],
    };
    const linear = (hex: string) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
    const as = (hex: string, m: number[][]) =>
      `#${m.map((row) => Math.min(1, Math.max(0, row.reduce((sum, x, i) => sum + x * linear(hex)[i]!, 0)))).map((v) => Math.round(255 * (v <= 0.0031308 ? v * 12.92 : 1.055 * v ** (1 / 2.4) - 0.055)).toString(16).padStart(2, "0")).join("")}`;
    const apart = (a: string, b: string) => {
      const at = (hex: string) => {
        const [l, c, h] = lchOf(hex);
        return [l, c * Math.cos((h * Math.PI) / 180), c * Math.sin((h * Math.PI) / 180)] as const;
      };
      const [x, y] = [at(a), at(b)];
      return Math.hypot(x[0] - y[0], x[1] - y[1], x[2] - y[2]);
    };
    for (const paper of [undefined, ...SUGGESTIONS.paper.map((s) => s.id), "#000000", "#ffffff", "#7a3cff"]) {
      const p = paletteOf(theme, paper ? { paper } : {}, mode);
      for (const [who, m] of Object.entries(seen)) expect(apart(as(p.income, m), as(p.spend, m)), `${who} on ${paper ?? "its own"}`).toBeGreaterThan(0.07);
    }
  });
});

test("a color that is already read is used as it is", () => {
  const p = paletteOf(THEMES[0], { accent: "#7a1fa2" }, "light");
  expect(p.accent).toBe("#7a1fa2");
  expect(wasAdjusted("#7a1fa2", p.accent)).toBe(false);
  const night = paletteOf(THEMES[0], { accent: "#7a1fa2" }, "dark");
  expect(wasAdjusted("#7a1fa2", night.accent)).toBe(true);
  // It is still the same hue.
  expect(Math.abs(lchOf(night.accent)[2] - lchOf("#7a1fa2")[2])).toBeLessThan(3);
  expect(wasAdjusted("blue", "#123456")).toBe(false);
});

test("a black background by day is a light gray, and by night it is black", () => {
  expect(lchOf(paletteOf(THEMES[0], { paper: "#000000" }, "light").paper)[0]).toBeGreaterThan(0.9);
  expect(paletteOf(THEMES[0], { paper: "#000000" }, "dark").paper).toBe("#000000");
});

test("says when the accent looks like an alert", () => {
  expect(looksLikeAlert(paletteOf(THEMES[0], { accent: "#a82a20" }, "light"))).toBe(true);
  for (const mode of MODES) expect(looksLikeAlert(paletteOf(THEMES[0], { accent: "#d01c1c" }, mode))).toBe(true);
  for (const s of SUGGESTIONS.accent) for (const mode of MODES) expect(looksLikeAlert(paletteOf(THEMES[0], { accent: s.id }, mode)), s.id).toBe(false);
});

test("goes from one way of writing a color to the other", () => {
  for (const hex of ["#000000", "#ffffff", "#3a3ca6", "#ff2bd6", "#7f7f7f", "#00ff00"]) expect(hexOf(lchOf(hex))).toBe(hex);
  expect(["#12345", "#ABCDEF", "123456", "#12345g"].some(isHex)).toBe(false);
});

test("each thing there is to see lets everything be read, as it was drawn", () => {
  const seasonOfScene: Record<SceneId, SeasonId> = { winter: "winter", spring: "spring", summer: "summer", autumn: "autumn", love: "autumn", halloween: "autumn", candles: "winter", christmas: "winter", fireworks: "winter" };
  for (const [scene, colors] of Object.entries(SCENE_COLORS))
    for (const mode of MODES) {
      const p = SEASONS[seasonOfScene[scene as SceneId]][mode];
      expect(colors[mode].soft.map((c) => behind(p, c)), `${scene}, ${mode}`).toEqual(colors[mode].soft);
      expect(looksLikeAlert(p), scene).toBe(false);
    }
});
