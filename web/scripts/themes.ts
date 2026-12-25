/**
 * Writes what the web and the app need from `themes/`, the only place where the values of each theme are.
 * `pnpm themes`, after changing any of them. A test fails if what is written is not up to date.
 */
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { tint } from "../src/shared/tint.ts";
import type { Colors, Mode, Palette, Suggestion, Theme } from "../src/shared/themes.ts";

const ROOT = join(import.meta.dirname, "../..");
const read = <T>(path: string): T => JSON.parse(readFileSync(join(ROOT, "themes", path), "utf8")) as T;

/** In the order of the gallery. The first one is the one of whoever has not chosen. */
const THEMES = ["keel"].map((id) => read<Theme>(`${id}.json`));
const SUGGESTIONS = read<Record<keyof Colors, Suggestion[]>>("suggestions.json");
const FIRST = THEMES[0]!;
const MODES = ["light", "dark"] as const;
const NOTE = "Made by web/scripts/themes.ts from themes/. Change it there.";

const kebab = (s: string) => s.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`);
const colorsOf = (p: Palette) => Object.entries(p).flatMap(([k, v]) => (Array.isArray(v) ? v.map((h: string, i) => [`hue-${i}`, h] as const) : [[kebab(k), v as string] as const]));

function css({ id, light, dark, style }: Theme) {
  const night = Object.fromEntries(colorsOf(dark));
  const lines = [
    ...colorsOf(light).map(([k, v]) => `--${k}: light-dark(${v}, ${night[k]});`),
    `--radius-small: ${style.corners.small}px;`,
    `--radius: ${style.corners.control}px;`,
    `--radius-bubble: ${style.corners.bubble}px;`,
    `--radius-card: ${style.corners.card}px;`,
    `--radius-sheet: ${style.corners.sheet}px;`,
    `--line-width: ${style.border}px;`,
    `--shadow: ${style.shadow ? `0 ${style.shadow / 4}px ${style.shadow}px rgb(0 0 0 / 0.14)` : "none"};`,
    // As it is when it is solid: mixing it would cost the browser a step.
    `--surface: ${style.surface < 1 ? `color-mix(in srgb, var(--sheet) ${style.surface * 100}%, transparent)` : "var(--sheet)"};`,
    `--bar-surface: ${style.surface < 1 ? `color-mix(in srgb, var(--paper) ${style.surface * 100}%, transparent)` : "var(--paper)"};`,
    `--behind: ${style.blur ? `blur(${style.blur}px)` : "none"};`,
    `--glow: ${style.glow ? `0 0 ${style.glow}px color-mix(in srgb, var(--accent) 60%, transparent)` : "none"};`,
    `--pace: ${style.pace};`,
    `--figures: ${FIGURES[style.figures]};`,
    `--stroke: ${style.chart.stroke}px;`,
    `--bar-corner: ${style.chart.corner}px;`,
  ];
  return `${id === FIRST.id ? ":root,\n" : ""}[data-look="${id}"] {\n${lines.map((l) => `  ${l}\n`).join("")}}\n`;
}
const FIGURES = { sans: "inherit" };

const number = (n: number) => `${n}f`;
const color = (hex: string) => `Color(0xff${hex.slice(1)})`;
const kotlinPalette = (p: Palette, pad: string) =>
  `Palette(\n${Object.entries(p)
    .map(([k, v]) => `${pad}    ${k} = ${Array.isArray(v) ? `listOf(${v.map(color).join(", ")})` : color(v as string)},\n`)
    .join("")}${pad})`;
const kotlinSuggestions = (list: Suggestion[]) => `listOf(\n${list.map((s) => `        Suggestion("${s.id}", "${s.name}", ${color(s.light)}, ${color(s.dark)}),\n`).join("")}    )`;

function kotlin() {
  const themes = THEMES.map((t) => {
    const { corners: c, chart } = t.style;
    const style = [
      `corners = Corners(small = ${c.small}.dp, control = ${c.control}.dp, bubble = ${c.bubble}.dp, card = ${c.card}.dp, sheet = ${c.sheet}.dp)`,
      `border = ${t.style.border}.dp`, `shadow = ${t.style.shadow}.dp`, `surface = ${number(t.style.surface)}`, `blur = ${t.style.blur}.dp`, `glow = ${t.style.glow}.dp`,
      `pace = ${number(t.style.pace)}`, `figures = Figures.${t.style.figures[0]!.toUpperCase()}${t.style.figures.slice(1)}`, `chart = ChartStyle(stroke = ${chart.stroke}.dp, corner = ${chart.corner}.dp)`,
    ];
    return `    Theme(\n        id = "${t.id}", name = "${t.name}",\n        light = ${kotlinPalette(t.light, "        ")},\n        dark = ${kotlinPalette(t.dark, "        ")},\n        style = Style(\n${style.map((s) => `            ${s},\n`).join("")}        ),\n    ),\n`;
  });
  return `// ${NOTE}
package io.creies.keel.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The first one is the one of whoever has not chosen. */
val THEMES = listOf(
${themes.join("")})

val SUGGESTIONS = Suggestions(
${Object.entries(SUGGESTIONS).map(([k, list]) => `    ${k} = ${kotlinSuggestions(list)},\n`).join("")})
`;
}

const xml = (p: Palette, isLight: boolean) => `<?xml version="1.0" encoding="utf-8"?>
<!-- ${NOTE} Of the first theme: for the widget and for what is seen before the first frame. -->
<resources>
${(["paper", "sheet", "ink", "accent", "onAccent"] as const).map((k) => `    <color name="${kebab(k).replaceAll("-", "_")}">${p[k]}</color>\n`).join("")}    <bool name="light">${isLight}</bool>
</resources>
`;

/** Some of each kind, to check that the web and the app make the same colors. */
const TRIED: Colors[] = [
  {}, { accent: "blue" }, { accent: "#ff2bd6" }, { accent: "#ffe600" }, { accent: "#000000" }, { accent: "#ffffff" }, { accent: "#e01010" }, { accent: "unknown" },
  { paper: "sand" }, { paper: "plain" }, { paper: "#000000" }, { paper: "#ffffff" }, { paper: "#7a3cff" }, { paper: "#00ff88" }, { paper: "#808080" },
  { chart: "copper" }, { chart: "#00e5ff" }, { chart: "#101010" },
  { accent: "#39ff14", paper: "#120024", chart: "#ff6ec7" }, { accent: "teal", paper: "#ffd9e8", chart: "blue" },
];
const vectors = () => THEMES.flatMap((t) => MODES.flatMap((mode: Mode) => TRIED.map((colors) => ({ theme: t.id, mode, colors, palette: tint(t[mode], colors, SUGGESTIONS, mode) }))));

const RES = "android/app/src/main/res";
export const files = (): Record<string, string> => ({
  "web/src/themes.css": `/* ${NOTE} */\n${THEMES.map(css).join("")}`,
  "web/src/shared/themes.ts": `// ${NOTE}
export type Mode = "light" | "dark";
/** Chosen by a person for a theme: the name of a suggestion or \`#rrggbb\`. */
export type Colors = { accent?: string; paper?: string; chart?: string };
export type Suggestion = { id: string; name: string; light: string; dark: string };
export type Palette = {
${Object.entries(FIRST.light).map(([k, v]) => `  ${k}: ${Array.isArray(v) ? "string[]" : "string"};\n`).join("")}};
export type Style = {
  corners: { small: number; control: number; bubble: number; card: number; sheet: number };
  border: number;
  shadow: number;
  surface: number;
  blur: number;
  glow: number;
  pace: number;
  figures: "sans";
  chart: { stroke: number; corner: number };
};
export type Theme = { id: string; name: string; light: Palette; dark: Palette; style: Style };

/** The first one is the one of whoever has not chosen. */
export const THEMES: [Theme, ...Theme[]] = ${JSON.stringify(THEMES, null, 2)};

export const SUGGESTIONS: Record<keyof Colors, Suggestion[]> = ${JSON.stringify(SUGGESTIONS, null, 2)};
`,
  "android/app/src/main/kotlin/io/creies/keel/shared/Themes.kt": kotlin(),
  [`${RES}/values/colors.xml`]: xml(FIRST.light, true),
  [`${RES}/values-night/colors.xml`]: xml(FIRST.dark, false),
  "themes/vectors.json": `[\n${vectors().map((v) => `  ${JSON.stringify(v)}`).join(",\n")}\n]\n`,
});

export const written = (path: string) => readFileSync(join(ROOT, path), "utf8").replaceAll("\r\n", "\n");

if (import.meta.main) {
  for (const [path, text] of Object.entries(files())) {
    mkdirSync(dirname(join(ROOT, path)), { recursive: true });
    writeFileSync(join(ROOT, path), text);
  }
}
