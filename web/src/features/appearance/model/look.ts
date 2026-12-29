import type { LookPiece } from "../../../api/types/appearance/LookPiece";
import type { LookPieceChange } from "../../../api/types/appearance/LookPieceChange";
import { seasonOf } from "./calendar.ts";
import { today } from "../../../shared/lib/dates.ts";
import { SCENE_COLORS, SEASONS, SUGGESTIONS, THEMES, type Colors, type Mode, type Palette, type SceneId, type Theme } from "./themes.ts";
import { behind, tint } from "./tint.ts";
import { locale } from "../../../shared/language/current.ts";
import { tr } from "../../../shared/language/tr.ts";

/**
 * How a person wants Keel to look, in pieces: the theme in use, the colors chosen for each theme of Keel and
 * the themes they made, and whether there are adornments over any of them. Each piece is changed, sent and received on its own.
 */
export type Entry = { value: LookPiece | null; at: number; pending?: boolean };
export type LookState = {
  /** Whether this device follows the others. */
  sync: boolean;
  pieces: Record<string, Entry>;
};
export const ACTIVE = "active";
/** Its `theme` only says `on`: a version that does not know it leaves it alone. */
export const ADORNMENTS = "adornments";
export const WITH_ADORNMENTS: LookPiece = { theme: "on" };
export const MAX_MINE = 30;
export const NO_LOOK: LookState = { sync: true, pieces: {} };

/** A theme as it is worn: one of Keel with its colors, or one the person made. */
export type Outfit = { id: string; name: string; theme: Theme; colors: Colors; mine: boolean };

/** The one that changes with the date is made once for each thing there is to see. */
const dressed = new Map<string, Theme>();
export function inSeason(theme: Theme, date: string): Theme {
  if (!theme.season) return theme;
  const { season, scene } = seasonOf(date);
  let t = dressed.get(scene);
  if (!t) dressed.set(scene, (t = { ...theme, ...SEASONS[season], adornments: SCENE_COLORS[scene], season }));
  return t;
}
export const themeOf = (id: string, date?: string) => {
  const t = THEMES.find((x) => x.id === id);
  return t?.season ? inSeason(t, date ?? today()) : t;
};

export const isAdorned = (s: LookState) => s.pieces[ADORNMENTS]?.value?.theme === WITH_ADORNMENTS.theme;
/** What there is to see with a theme, if it has it or the person wants it over all of them. */
export const sceneOf = (theme: Theme, adorned: boolean, date?: string): SceneId | undefined => (theme.season || adorned ? seasonOf(date ?? today()).scene : undefined);

function colorsOf(p: LookPiece | null | undefined): Colors {
  const c: Colors = {};
  for (const k of ["accent", "paper", "chart"] as const) if (p?.[k]) c[k] = p[k];
  return c;
}

export function outfits(s: LookState, date?: string): Outfit[] {
  const own = THEMES.map(({ id }) => themeOf(id, date)!).map((theme) => ({ id: theme.id, name: tr(theme.name), theme, colors: colorsOf(s.pieces[theme.id]?.value), mine: false }));
  const made = Object.entries(s.pieces).flatMap(([id, { value }]) => {
    // One made on a newer version, from a theme that is not here yet, waits without being lost.
    const theme = value?.name && themeOf(value.theme, date);
    return theme ? [{ id, name: value.name!, theme, colors: colorsOf(value), mine: true }] : [];
  });
  return [...own, ...made.sort((a, b) => a.name.localeCompare(b.name, locale) || a.id.localeCompare(b.id))];
}

export function worn(s: LookState, date?: string): Outfit {
  const all = outfits(s, date);
  return all.find((o) => o.id === s.pieces[ACTIVE]?.value?.theme) ?? all[0]!;
}

export function change(s: LookState, changes: Record<string, LookPiece | null>, now: number): LookState {
  const pieces = { ...s.pieces };
  for (const [key, value] of Object.entries(changes)) pieces[key] = { value, at: now, pending: true };
  return { ...s, pieces };
}

export const pending = (s: LookState) => (s.sync ? Object.entries(s.pieces).filter(([, p]) => p.pending) : []);

export const toSend = (s: LookState, now: number): LookPieceChange[] =>
  pending(s).map(([key, p]) => ({ key, value: p.value, ago: Math.max(0, now - p.at) }));

/** What Keel has now wins, except over what changed here while it was answering. */
export function receive(now: LookState, sent: LookState, theirs: Record<string, LookPiece>): LookState {
  if (!now.sync) return now;
  const pieces: Record<string, Entry> = {};
  for (const [key, p] of Object.entries(now.pieces)) if (p.pending && p !== sent.pieces[key]) pieces[key] = p;
  for (const [key, value] of Object.entries(theirs)) pieces[key] ??= { value, at: 0 };
  // Almost always nothing changed: whoever is looking does not have to be told.
  return JSON.stringify(pieces) === JSON.stringify(now.pieces) ? now : { ...now, pieces };
}

export const isSame = (a: Colors, b: Colors) => (["accent", "paper", "chart"] as const).every((k) => a[k] === b[k]);

export const paletteOf = (theme: Theme, colors: Colors, mode: Mode): Palette => tint(theme[mode], colors, SUGGESTIONS, mode);

/** What the page has to override of the theme in `themes.css`. Without chosen colors, nothing. */
export function variablesOf(theme: Theme, colors: Colors): Record<string, string> {
  const [light, dark] = [paletteOf(theme, colors, "light"), paletteOf(theme, colors, "dark")];
  if (light === theme.light && dark === theme.dark) return {};
  const all: Record<string, string> = {};
  for (const key of Object.keys(light) as (keyof Palette)[]) {
    const [day, night] = [light[key], dark[key]];
    if (typeof day === "string") all[`--${key.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`] = `light-dark(${day}, ${night as string})`;
    else day.forEach((c, i) => (all[`--${key === "hues" ? "hue" : key === "tubes" ? "tube" : key}-${i}`] = `light-dark(${c}, ${night[i]!})`));
  }
  return all;
}

/** The colors of the adornments over a theme: what passes behind a text always lets it be read. */
export function adornmentVariables(theme: Theme, colors: Colors): Record<string, string> {
  const [day, night] = [adornmentColors(theme, colors, "light"), adornmentColors(theme, colors, "dark")];
  return Object.fromEntries(Object.keys(day).map((k) => [`--${k}`, `light-dark(${day[k]}, ${night[k]})`]));
}
export function adornmentColors(theme: Theme, colors: Colors, mode: Mode): Record<string, string> {
  const p = paletteOf(theme, colors, mode);
  const { soft, strong, wood, flame } = theme.adornments[mode];
  return { ...Object.fromEntries([...soft.map((c, i) => [`flake${i}`, behind(p, c)]), ...strong.map((c, i) => [`strong${i}`, c])]), wood, flame };
}

/** What a theme changes in how things are laid out: `styles.css` asks for it by name. The first one has nothing to say. */
export const marksOf = ({ id, style, season }: Theme) => ({
  "data-look": id,
  "data-season": season,
  "data-cards": style.cards === "plain" ? undefined : style.cards,
  "data-chart": style.chart.kind === "bars" ? undefined : style.chart.kind,
  "data-feel": style.feel === "calm" ? undefined : style.feel,
});
