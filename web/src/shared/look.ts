import type { LookPiece } from "../api/types/LookPiece";
import type { LookPieceChange } from "../api/types/LookPieceChange";
import { SUGGESTIONS, THEMES, type Colors, type Mode, type Palette, type Theme } from "./themes.ts";
import { tint } from "./tint.ts";

/**
 * How a person wants Keel to look, in pieces: the theme in use, the colors chosen for each theme of Keel and
 * the themes they made. Each piece is changed, sent and received on its own.
 */
export type Entry = { value: LookPiece | null; at: number; pending?: boolean };
export type LookState = {
  /** Whether this device follows the others. */
  sync: boolean;
  pieces: Record<string, Entry>;
};
export const ACTIVE = "active";
export const MAX_MINE = 30;
export const NO_LOOK: LookState = { sync: true, pieces: {} };

/** A theme as it is worn: one of Keel with its colors, or one the person made. */
export type Outfit = { id: string; name: string; theme: Theme; colors: Colors; mine: boolean };

const themeOf = (id: string) => THEMES.find((t) => t.id === id);

function colorsOf(p: LookPiece | null | undefined): Colors {
  const c: Colors = {};
  for (const k of ["accent", "paper", "chart"] as const) if (p?.[k]) c[k] = p[k];
  return c;
}

export function outfits(s: LookState): Outfit[] {
  const own = THEMES.map((theme) => ({ id: theme.id, name: theme.name, theme, colors: colorsOf(s.pieces[theme.id]?.value), mine: false }));
  const made = Object.entries(s.pieces).flatMap(([id, { value }]) => {
    // One made on a newer version, from a theme that is not here yet, waits without being lost.
    const theme = value?.name && themeOf(value.theme);
    return theme ? [{ id, name: value.name!, theme, colors: colorsOf(value), mine: true }] : [];
  });
  return [...own, ...made.sort((a, b) => a.name.localeCompare(b.name, "es") || a.id.localeCompare(b.id))];
}

export function worn(s: LookState): Outfit {
  const all = outfits(s);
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

/** What a theme changes in how things are laid out: `styles.css` asks for it by name. The first one has nothing to say. */
export const marksOf = ({ id, style }: Theme) => ({
  "data-look": id,
  "data-cards": style.cards === "plain" ? undefined : style.cards,
  "data-chart": style.chart.kind === "bars" ? undefined : style.chart.kind,
  "data-feel": style.feel === "calm" ? undefined : style.feel,
});
