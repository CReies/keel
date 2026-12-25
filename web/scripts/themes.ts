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
const THEMES = ["keel", "pastel", "dots", "neon", "glass"].map((id) => read<Theme>(`${id}.json`));
const SUGGESTIONS = read<Record<keyof Colors, Suggestion[]>>("suggestions.json");
const FIRST = THEMES[0]!;
const MODES = ["light", "dark"] as const;
const NOTE = "Made by web/scripts/themes.ts from themes/. Change it there.";

const kebab = (s: string) => s.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`);
const ONE = { hues: "hue", soft: "soft", tubes: "tube" };
const colorsOf = (p: Palette) => Object.entries(p).flatMap(([k, v]) => (Array.isArray(v) ? v.map((c: string, i) => [`${ONE[k as "hues"]}-${i}`, c] as const) : [[kebab(k), v as string] as const]));

function css({ id, light, dark, style }: Theme) {
  const night = Object.fromEntries(colorsOf(dark));
  const lines = [
    ...colorsOf(light).map(([k, v]) => `--${k}: light-dark(${v}, ${night[k]});`),
    ...Object.entries(style.corners).map(([k, v]) => `--radius${k === "control" ? "" : `-${k}`}: ${v}px;`),
    `--line-width: ${style.border}px;`,
    `--shadow: ${style.shadow ? `0 ${style.shadow / 4}px ${style.shadow}px rgb(0 0 0 / 0.14)` : "none"};`,
    // As it is when it is solid: mixing it would cost the browser a step.
    `--surface: ${style.surface < 1 ? `color-mix(in srgb, var(--sheet) ${style.surface * 100}%, transparent)` : "var(--sheet)"};`,
    `--bar-surface: ${style.surface < 1 ? `color-mix(in srgb, var(--paper) ${style.surface * 100}%, transparent)` : "var(--paper)"};`,
    `--behind: ${style.blur ? `blur(${style.blur}px)` : "none"};`,
    `--glow: ${style.glow ? `0 0 ${style.glow * 1.4}px ${HALO("--fill")}` : "none"};`,
    // Over what moves: what is written on it is read whatever goes by behind.
    `--nav: ${style.surface < 1 ? "color-mix(in srgb, var(--sheet) 84%, transparent)" : style.corners.bar ? "var(--surface)" : "var(--bar-surface)"};`,
    `--grid: ${style.grid ? `radial-gradient(color-mix(in srgb, var(--rule) 55%, var(--paper)) 1.1px, transparent 1.3px) 0 0 / ${style.grid}px ${style.grid}px` : style.cards === "glass" ? STAINS : "none"};`,
    `--pace: ${style.pace};`,
    `--ease-lively: ${EASE[style.feel]};`,
    ...FIGURES[style.figures],
    ...CHOSEN[style.chosen],
    ...CONTROLS[style.controls],
    // What is still to be filled: on a colored card, a little of the ink.
    ...(style.corners.segment > 10 ? ["--segment-corner: var(--radius-segment);", "--segment-gap: 6px;"] : ["--segment-corner: 0;", "--segment-gap: -1px;"]),
    `--segment-pad: ${style.controls === "line" ? 0 : 4}px;`,
    `--nav-line: ${{ plain: "var(--rule)", line: "var(--rule)", soft: "transparent", lit: "var(--accent)", glass: SHINE }[style.cards]};`,
    `--groove: ${style.cards === "soft" || style.cards === "glass" ? "color-mix(in srgb, var(--ink) 14%, transparent)" : style.chart.kind === "dots" ? "var(--rule)" : "var(--track)"};`,
    `--stroke: ${style.chart.stroke}px;`,
    `--bar-corner: ${style.chart.corner}px;`,
    ...CHART[style.chart.kind],
  ];
  return `${id === FIRST.id ? ":root,\n" : ""}[data-look="${id}"] {\n${lines.map((l) => `  ${l}\n`).join("")}}\n`;
}
const EASE = { calm: "ease-out", bouncy: "cubic-bezier(0.34, 1.5, 0.5, 1)", dry: "cubic-bezier(0.2, 0, 0, 1)", spark: "cubic-bezier(0.2, 0.9, 0.3, 1)", smooth: "cubic-bezier(0.22, 1, 0.36, 1)" };
/** The light around a color: by day it is only a trace. */
const HALO = (color: string) => `light-dark(color-mix(in srgb, var(${color}) 30%, transparent), color-mix(in srgb, var(${color}) 62%, transparent))`;
/** The edge of a piece of glass. */
const SHINE = "light-dark(rgb(255 255 255 / 0.95), rgb(255 255 255 / 0.3))";
/** Colors that fade into each other, behind everything. */
const STAINS = [["12% 8%", 42], ["95% 26%", 44], ["8% 62%", 44], ["92% 88%", 46]].map(([at, size], i) => `radial-gradient(circle at ${at}, var(--soft-${i}) 0, transparent ${size}%)`).join(", ");
/** By name: `inherit` would take the ones of the theme that is around a sample. */
const SANS = '"Keel Sans", Candara, system-ui, sans-serif';
const FIGURES = {
  sans: [`--figures: ${SANS};`, "--figure-weight: 600;", "--figure-in: none;"],
  dots: [`--figures: "Keel Dots", ${SANS};`, "--figure-weight: 900;", "--figure-in: assemble;"],
};
const CHOSEN = { ink: ["--chosen: var(--ink);", "--on-chosen: var(--paper);"], fill: ["--chosen: var(--fill);", "--on-chosen: var(--on-fill);"], tube: ["--chosen: var(--tube-1);", "--on-chosen: var(--paper);"] };
const CONTROLS = { line: ["--control: transparent;", "--control-line: var(--border);"], soft: ["--control: var(--track);", "--control-line: transparent;"], glass: ["--control: var(--surface);", `--control-line: ${SHINE};`] };
const FULL_BAR = ["--bar-start: 0;", "--bar-mask: none;", "--ring-mask: none;", "--gauge: 6px;", "--gauge-mask: none;", "--dash: none;", "--key-corner: 2px;"];
/** In dots, a mask leaves them on what would be a bar: one more for each step, whole at the axis. */
const DOTS = (from: string, step: string) => `radial-gradient(circle closest-side, ${from}) ${step}`;
const CHART = {
  bars: FULL_BAR,
  round: ["--bar-start: var(--bar-corner);", ...FULL_BAR.slice(1, 3), "--gauge: 10px;", ...FULL_BAR.slice(4, 6), "--key-corner: 50%;"],
  lit: [...FULL_BAR.slice(0, -1), "--key-corner: 50%;"],
  glass: ["--bar-start: 2px;", ...FULL_BAR.slice(1, 3), "--gauge: 8px;", ...FULL_BAR.slice(4, 6), "--key-corner: 50%;"],
  dots: [
    "--bar-start: 0;",
    `--bar-mask: ${DOTS("#000 82%, transparent 90%", "center bottom / 100% var(--dot) repeat-y")};`,
    `--ring-mask: ${DOTS("transparent 48%, #000 56%, #000 82%, transparent 90%", "center bottom / 100% var(--dot) repeat-y")};`,
    "--gauge: 8px;",
    `--gauge-mask: ${DOTS("#000 74%, transparent 84%", "left center / 10px 100% repeat-x")};`,
    "--dash: 0 8;",
    "--key-corner: 50%;",
  ],
};

const number = (n: number) => `${n}f`;
const color = (hex: string) => `Color(0xff${hex.slice(1)})`;
const kotlinPalette = (p: Palette, pad: string) =>
  `Palette(\n${Object.entries(p)
    .map(([k, v]) => `${pad}    ${k} = ${Array.isArray(v) ? `listOf(${v.map(color).join(", ")})` : color(v as string)},\n`)
    .join("")}${pad})`;
const kotlinSuggestions = (list: Suggestion[]) => `listOf(\n${list.map((s) => `        Suggestion("${s.id}", "${s.name}", ${color(s.light)}, ${color(s.dark)}),\n`).join("")}    )`;

function kotlin() {
  const themes = THEMES.map((t) => {
    const { corners, chart } = t.style;
    const enumOf = (type: string, value: string) => `${type}.${value[0]!.toUpperCase()}${value.slice(1)}`;
    const style = [
      `corners = Corners(${Object.entries(corners).map(([k, v]) => `${k} = ${v}.dp`).join(", ")})`,
      `border = ${t.style.border}.dp`, `shadow = ${t.style.shadow}.dp`, `surface = ${number(t.style.surface)}`, `blur = ${t.style.blur}.dp`, `glow = ${t.style.glow}.dp`,
      `pace = ${number(t.style.pace)}`, `feel = ${enumOf("Feel", t.style.feel)}`, `figures = ${enumOf("Figures", t.style.figures)}`, `chosen = ${enumOf("Chosen", t.style.chosen)}`,
      `controls = ${enumOf("Controls", t.style.controls)}`, `cards = ${enumOf("Cards", t.style.cards)}`, `grid = ${t.style.grid}.dp`,
      `chart = ChartStyle(${enumOf("ChartKind", chart.kind)}, stroke = ${chart.stroke}.dp, corner = ${chart.corner}.dp)`,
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
  corners: { ${Object.keys(FIRST.style.corners).map((k) => `${k}: number`).join("; ")} };
  border: number;
  shadow: number;
  surface: number;
  blur: number;
  glow: number;
  pace: number;
  /** How it moves and vibrates. */
  feel: "calm" | "bouncy" | "dry" | "spark" | "smooth";
  figures: "sans" | "dots";
  /** What the chosen option has behind. */
  chosen: "ink" | "fill" | "tube";
  /** Whether what can be touched has an outline, a soft color or is glass. */
  controls: "line" | "soft" | "glass";
  /** Whether what goes together is only separated, or has an outline, a soft color, a lit edge or is glass. */
  cards: "plain" | "line" | "soft" | "lit" | "glass";
  /** Space between the dots of the background. */
  grid: number;
  chart: { kind: "bars" | "round" | "dots" | "lit" | "glass"; stroke: number; corner: number };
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
