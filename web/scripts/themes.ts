/**
 * Writes what the web and the app need from `themes/`, the only place where the values of each theme are.
 * `pnpm themes`, after changing any of them. A test fails if what is written is not up to date.
 */
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { seasonOf } from "../src/features/appearance/model/calendar.ts";
import { behind, tint } from "../src/features/appearance/model/tint.ts";
import type { AdornmentColors, Both, Colors, Mode, Palette, SceneId, SeasonId, Suggestion, Theme } from "../src/features/appearance/model/themes.ts";
import { draw, type Piece, type Shapes } from "./drawings.ts";

const ROOT = join(import.meta.dirname, "../..");
const read = <T>(path: string): T => JSON.parse(readFileSync(join(ROOT, "themes", path), "utf8")) as T;

/** The one that changes with the date. By itself, it is the one of winter. */
const CHANGING = read<Pick<Theme, "id" | "name" | "style"> & { seasons: Record<SeasonId, Both<Palette>>; scenes: Record<SceneId, Both<AdornmentColors>> }>("seasons.json");
const { seasons: SEASONS, scenes: SCENES, ...looks } = CHANGING;
const WINTER: Theme = { id: looks.id, name: looks.name, ...SEASONS.winter, adornments: SCENES.winter, style: looks.style, season: "winter" };
/** In the order of the gallery. The first one is the one of whoever has not chosen. */
const THEMES = [...["keel", "pastel", "dots", "neon", "glass"].map((id) => read<Theme>(`${id}.json`)), WINTER];
const SUGGESTIONS = read<Record<keyof Colors, Suggestion[]>>("suggestions.json");
const FIRST = THEMES[0]!;
const MODES = ["light", "dark"] as const;
const NOTE = "Made by web/scripts/themes.ts from themes/. Change it there.";

const kebab = (s: string) => s.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`);
const ONE = { hues: "hue", soft: "soft", tubes: "tube" };
const colorsOf = (p: Palette) => Object.entries(p).flatMap(([k, v]) => (Array.isArray(v) ? v.map((c: string, i) => [`${ONE[k as "hues"]}-${i}`, c] as const) : [[kebab(k), v as string] as const]));

function cssColors({ light, dark }: Both<Palette>) {
  const night = Object.fromEntries(colorsOf(dark));
  return colorsOf(light).map(([k, v]) => `--${k}: light-dark(${v}, ${night[k]});`);
}
const block = (selector: string, lines: string[]) => `${selector} {\n${lines.map((l) => `  ${l}\n`).join("")}}\n`;

function css({ id, light, dark, style }: Theme) {
  const lines = [
    ...cssColors({ light, dark }),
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
  return block(`${id === FIRST.id ? ":root,\n" : ""}[data-look="${id}"]`, lines);
}
const cssSeasons = () => (["spring", "summer", "autumn"] as const).map((s) => block(`[data-look="${WINTER.id}"][data-season="${s}"]`, cssColors(SEASONS[s]))).join("");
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
const kotlinAdornments = (a: AdornmentColors) => `Adornments(listOf(${a.soft.map(color).join(", ")}), listOf(${a.strong.map(color).join(", ")}), wood = ${color(a.wood)}, flame = ${color(a.flame)})`;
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
    return `    Theme(\n        id = "${t.id}", name = "${t.name}",\n        light = ${kotlinPalette(t.light, "        ")},\n        dark = ${kotlinPalette(t.dark, "        ")},\n        style = Style(\n${style.map((s) => `            ${s},\n`).join("")}        ),\n        adornments = Both(${kotlinAdornments(t.adornments.light)}, ${kotlinAdornments(t.adornments.dark)}),${t.season ? "\n        season = Season.Winter," : ""}\n    ),\n`;
  });
  return `// ${NOTE}
package io.creies.keel.core.design.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class Season { ${Object.keys(SEASONS).map(capital).join(", ")} }

/** What there is to see on a day: its season, or a special date. */
enum class Scene(val label: String, /** Next to a leading figure. */ val corner: Boolean = false, /** Along the top. */ val edge: Boolean = false, /** Where a page ends. */ val ground: Boolean = false) {
${drawnScenes().map(([id, s]) => `    ${capital(id)}(${[`"${sceneNames()[id]}"`, ...(["corner", "edge", "ground"] as const).filter((k) => s[k]).map((k) => `${k} = true`)].join(", ")}),\n`).join("")}}

/** The first one is the one of whoever has not chosen. */
val THEMES = listOf(
${themes.join("")})

val SUGGESTIONS = Suggestions(
${Object.entries(SUGGESTIONS).map(([k, list]) => `    ${k} = ${kotlinSuggestions(list)},\n`).join("")})
`;
}

const capital = (s: string) => s[0]!.toUpperCase() + s.slice(1);

/** Apart: only whoever uses them pays for them. */
const kotlinSeasons = () => `// ${NOTE}
package io.creies.keel.core.design.theme

import androidx.compose.ui.graphics.Color

val SEASONS = mapOf(
${Object.entries(SEASONS).map(([s, p]) => `    Season.${capital(s)} to Both(\n        ${kotlinPalette(p.light, "        ")},\n        ${kotlinPalette(p.dark, "        ")},\n    ),\n`).join("")})

val SCENE_COLORS = mapOf(
${Object.entries(SCENES).map(([s, a]) => `    Scene.${capital(s)} to Both(\n        ${kotlinAdornments(a.light)},\n        ${kotlinAdornments(a.dark)},\n    ),\n`).join("")})
`;

type Falls = { shapes: string[]; count: number; size: Record<string, [number, number]>; speed: [number, number]; wind: [number, number]; sway: [number, number]; spin: number; tilt: number };
type Wave = { y: number; paint: string; phase: number; speed: number };
type RawArt = { width: number; parts: Parameters<typeof draw>[0] };
type RawScene = {
  name: string; falls: Falls; floor?: { kind: "drift"; layers: { d: string; paint: string }[] } | { kind: "waves"; layers: Wave[] };
  corner?: RawArt["parts"]; edge?: RawArt; ground?: { left?: RawArt; middle?: RawArt; right?: RawArt; waves?: Wave[] };
};
const DRAWN = read<{ shapes: Shapes; scenes: Record<SceneId, RawScene> }>("adornments.json");
const art = (a: RawArt | undefined) => a && { width: a.width, pieces: draw(a.parts, DRAWN.shapes) };
/** Only those that fall go on their own: the rest is already inside of what has them. */
const FALLING = [...new Set(Object.values(DRAWN.scenes).flatMap((s) => s.falls.shapes))];
const sceneNames = () => Object.fromEntries(Object.entries(DRAWN.scenes).map(([id, s]) => [id, s.name]));
const drawnShapes = () => Object.fromEntries(FALLING.map((k) => [k, draw(DRAWN.shapes[k]!, DRAWN.shapes)]));
const drawnScenes = () =>
  Object.entries(DRAWN.scenes).map(([id, { falls, floor, corner, edge, ground }]) => [id, {
    falls,
    ...(floor && { floor }),
    ...(corner && { corner: draw(corner, DRAWN.shapes) }),
    ...(edge && { edge: art(edge) }),
    ...(ground && { ground: { left: art(ground.left), middle: art(ground.middle), right: art(ground.right), waves: ground.waves } }),
  }] as const);

const kotlinPiece = (p: Piece) =>
  `Piece("${p.d}", Dye.${capital(p.paint)}${p.stroke ? `, stroke = ${number(p.stroke)}` : ""}${p.alpha ? `, alpha = ${number(p.alpha)}` : ""}${p.fades ? ", fades = true" : ""}${p.move ? `, move = Moves.${capital(p.move.kind)}, x = ${number(p.move.x)}, y = ${number(p.move.y)}, phase = ${number(p.move.phase)}` : ""})`;
const kotlinPieces = (list: Piece[], pad: string) => `listOf(\n${list.map((p) => `${pad}    ${kotlinPiece(p)},\n`).join("")}${pad})`;
const kotlinArt = (a: { width: number; pieces: Piece[] }, pad: string) => `Art(${number(a.width)}, ${kotlinPieces(a.pieces, pad)})`;
const kotlinWaves = (list: Wave[]) => `listOf(${list.map((w) => `Wave(${number(w.y)}, Dye.${capital(w.paint)}, phase = ${number(w.phase)}, speed = ${number(w.speed)})`).join(", ")})`;
const kotlinPair = ([a, b]: [number, number]) => `Reach(${number(a)}, ${number(b)})`;

function kotlinDrawings() {
  const falls = (f: Falls) =>
    `Falls(listOf(${f.shapes.map((s) => `Shape.${capital(s)}`).join(", ")}), count = ${f.count}, size = mapOf(${Object.entries(f.size).map(([k, v]) => `Shape.${capital(k)} to ${kotlinPair(v)}`).join(", ")}), speed = ${kotlinPair(f.speed)}, wind = ${kotlinPair(f.wind)}, swayX = ${number(f.sway[0])}, swayY = ${number(f.sway[1])}, spin = ${number(f.spin)}, tilt = ${number(f.tilt)})`;
  const scenes = drawnScenes().map(([id, s]) => {
    const g = s.ground;
    const lines = [
      `falls = ${falls(s.falls)}`,
      s.floor?.kind === "drift" && `drift = ${kotlinPieces(s.floor.layers, "        ")}`,
      s.floor?.kind === "waves" && `waves = ${kotlinWaves(s.floor.layers)}`,
      s.corner && `corner = ${kotlinPieces(s.corner, "        ")}`,
      s.edge && `edge = ${kotlinArt(s.edge, "        ")}`,
      g && `ground = Ground(\n${[...(["left", "middle", "right"] as const).map((k) => g[k] && `${k} = ${kotlinArt(g[k], "            ")}`), g.waves && `waves = ${kotlinWaves(g.waves)}`].filter(Boolean).map((l) => `            ${l},\n`).join("")}        )`,
    ];
    return `    Scene.${capital(id)} -> Drawing(\n${lines.filter(Boolean).map((l) => `        ${l},\n`).join("")}    )\n`;
  });
  return `// ${NOTE}
package io.creies.keel.core.design.theme

enum class Shape { ${FALLING.map(capital).join(", ")} }

fun piecesOf(shape: Shape): List<Piece> = when (shape) {
${Object.entries(drawnShapes()).map(([k, pieces]) => `    Shape.${capital(k)} -> ${kotlinPieces(pieces, "    ")}\n`).join("")}}

fun drawingOf(scene: Scene): Drawing = when (scene) {
${scenes.join("")}}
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
/** Each theme, and the one that changes in each season. */
const DRESSED: Theme[] = [...THEMES.slice(0, -1), ...Object.entries(SEASONS).map(([s, both]) => ({ ...WINTER, ...both, adornments: SCENES[s as SeasonId], season: s as SeasonId }))];
const vectors = () =>
  DRESSED.flatMap((t) =>
    MODES.flatMap((mode: Mode) =>
      TRIED.map((colors) => {
        const palette = tint(t[mode], colors, SUGGESTIONS, mode);
        return { theme: t.id, ...(t.season && { season: t.season }), mode, colors, palette, behind: t.adornments[mode].soft.map((c) => behind(palette, c)) };
      }),
    ),
  );
/** The first and the last day of each thing, and those around them. */
const DAYS = [
  "2026-01-01", "2026-01-02", "2026-02-28", "2028-02-29", "2026-03-01", "2026-05-31", "2026-06-01", "2026-08-31", "2026-09-01", "2026-09-13", "2026-09-14", "2026-09-19", "2026-09-20", "2026-09-21",
  "2024-09-15", "2024-09-16", "2024-09-22", "2024-09-23", "2029-09-09", "2029-09-10", "2029-09-15", "2029-09-16", "2029-09-17", "2026-10-24", "2026-10-25", "2026-10-31", "2026-11-01", "2026-11-30",
  "2026-12-01", "2026-12-06", "2026-12-07", "2026-12-08", "2026-12-09", "2026-12-25", "2026-12-26", "2026-12-30", "2026-12-31", "2027-01-01",
];

const RES = "android/app/src/main/res";
export const files = (): Record<string, string> => ({
  "web/src/app/styles/theme/themes.css": `/* ${NOTE} */\n${THEMES.map(css).join("")}${cssSeasons()}`,
  "web/src/features/appearance/model/themes.ts": `// ${NOTE}
export type Mode = "light" | "dark";
export type Both<T> = { light: T; dark: T };
export type SeasonId = ${Object.keys(SEASONS).map((s) => `"${s}"`).join(" | ")};
/** What there is to see on a day: its season, or a special date. */
export type SceneId = ${Object.keys(SCENES).map((s) => `"${s}"`).join(" | ")};
/** Of the adornments. What is \`soft\` may pass behind a text; the rest is only where there is none. */
export type AdornmentColors = { soft: string[]; strong: string[]; wood: string; flame: string };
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
export type Theme = { id: string; name: string; light: Palette; dark: Palette; adornments: Both<AdornmentColors>; style: Style; /** Only the one that changes with the date. */ season?: SeasonId };

/** The first one is the one of whoever has not chosen. */
export const THEMES: [Theme, ...Theme[]] = ${JSON.stringify(THEMES, null, 2)};

export const SUGGESTIONS: Record<keyof Colors, Suggestion[]> = ${JSON.stringify(SUGGESTIONS, null, 2)};

export const SEASONS: Record<SeasonId, Both<Palette>> = ${JSON.stringify(SEASONS, null, 2)};

export const SCENE_NAME: Record<SceneId, string> = ${JSON.stringify(sceneNames(), null, 2)};

/** What each one draws that takes room on the page: it has to be known before its drawings arrive. */
export const SCENE_HAS: Record<SceneId, string> = ${JSON.stringify(Object.fromEntries(drawnScenes().map(([id, s]) => [id, (["corner", "edge", "ground"] as const).filter((k) => s[k]).join(" ")])), null, 2)};

export const SCENE_COLORS: Record<SceneId, Both<AdornmentColors>> = ${JSON.stringify(SCENES, null, 2)};
`,
  "web/src/features/appearance/model/drawings.ts": `// ${NOTE}
import type { SceneId } from "./themes.ts";

export type Paint = "own" | "flake0" | "flake1" | "strong0" | "strong1" | "strong2" | "strong3" | "wood" | "flame" | "paper" | "sheet";
export type Move = { kind: "spin" | "twinkle" | "flicker" | "sway" | "beat" | "burst"; x: number; y: number; phase: number };
/** \`stroke\` is how wide its line is; without it, it is filled. */
export type Piece = { d: string; paint: Paint; stroke?: number; alpha?: number; /** From its center to nothing. */ fades?: true; move?: Move };
export type Art = { width: number; pieces: Piece[] };
export type Wave = { y: number; paint: Paint; phase: number; speed: number };
/** In pixels, seconds and degrees. */
export type Falls = { shapes: string[]; count: number; size: Record<string, [number, number]>; speed: [number, number]; wind: [number, number]; sway: [number, number]; spin: number; tilt: number };
export type Drawing = {
  /** What goes by behind everything, for a phone of 390 by 844. */ falls: Falls;
  /** Soft, always at the bottom. */ floor?: { kind: "drift"; layers: Piece[] } | { kind: "waves"; layers: Wave[] };
  /** Next to the leading figure. */ corner?: Piece[];
  /** Along the top, once and again. */ edge?: Art;
  /** Where the page ends. */ ground?: { left?: Art; middle?: Art; right?: Art; waves?: Wave[] };
};

export const SHAPES: Record<string, Piece[]> = ${JSON.stringify(drawnShapes(), null, 2)};

export const DRAWINGS: Record<SceneId, Drawing> = ${JSON.stringify(Object.fromEntries(drawnScenes()), null, 2)};
`,
  "android/app/src/main/kotlin/io/creies/keel/core/design/theme/Seasons.kt": kotlinSeasons(),
  "android/app/src/main/kotlin/io/creies/keel/core/design/theme/Drawings.kt": kotlinDrawings(),
  "themes/calendar.json": `[\n${DAYS.map((day) => `  ${JSON.stringify({ day, ...seasonOf(day) })}`).join(",\n")}\n]\n`,
  "android/app/src/main/kotlin/io/creies/keel/core/design/theme/Themes.kt": kotlin(),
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
