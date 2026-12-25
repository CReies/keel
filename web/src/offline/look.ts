import { useSyncExternalStore } from "react";
import { request, PATIENCE } from "../infrastructure/http/client.ts";
import type { Look } from "../api/types/Look";
import type { LookPiece } from "../api/types/LookPiece";
import { today } from "../shared/lib/dates.ts";
import { adornmentVariables, ADORNMENTS, change, isAdorned, marksOf, NO_LOOK, pending, receive, sceneOf, themeOf, toSend, variablesOf, WITH_ADORNMENTS, worn, type LookState } from "../shared/look.ts";
import { paintPaper } from "../shared/store.ts";
import { SCENE_HAS, THEMES, type Colors, type SceneId } from "../shared/themes.ts";
import { ownerId } from "../infrastructure/storage/owner.ts";

/**
 * Each person who uses this browser keeps their own look here, to see it at once and without a connection.
 * Before anyone gets in, it is the last one seen, without saying whose it is.
 */
const keyOf = (id: string) => `keel-look-${id}`;
const LAST = "keel-last-look";

let state = NO_LOOK;
let own: string | undefined;
const listeners = new Set<() => void>();
const root = document.documentElement;
let painted = "";
let scene: SceneId | undefined;

function parse<T>(key: string): T | undefined {
  try {
    return (JSON.parse(localStorage.getItem(key) ?? "null") as T | null) ?? undefined;
  } catch {
    return undefined;
  }
}

type Seen = { theme: string; colors: Colors; adorned?: boolean };
/** All that decides how it is seen, the day too if something changes with it. */
function seenAs({ theme, colors, adorned = false }: Seen) {
  const t = themeOf(theme) ?? THEMES[0];
  const day = t.season || adorned ? today() : undefined;
  return { t, scene: sceneOf(t, adorned, day), key: JSON.stringify([theme, colors, adorned, day]) };
}

function paint(seen: Seen) {
  const { t, scene: now, key } = seenAs(seen);
  const { colors } = seen;
  painted = key;
  scene = now;
  const marks = { ...marksOf(t), "data-scene": now, "data-has": now && SCENE_HAS[now] };
  for (const [name, value] of Object.entries(marks)) {
    if (value) root.setAttribute(name, value);
    else root.removeAttribute(name);
  }
  for (const name of [...root.style]) if (name.startsWith("--")) root.style.removeProperty(name);
  for (const [name, value] of Object.entries({ ...variablesOf(t, colors), ...(now && adornmentVariables(t, colors)) })) root.style.setProperty(name, value);
  paintPaper(t, colors);
  localStorage.setItem(LAST, JSON.stringify(seen));
}

/** From one look to the other little by little, if the browser can and the person has not asked for less motion. */
function dress(softly: boolean) {
  const o = worn(state);
  const seen = { theme: o.theme.id, colors: o.colors, adorned: isAdorned(state) };
  // While it changes, the page does not answer: never for nothing.
  if (painted === seenAs(seen).key) return;
  const put = () => {
    paint(seen);
    // The way to the new one waits for what is drawn with it.
    listeners.forEach((f) => f());
  };
  if (softly && document.startViewTransition && !matchMedia("(prefers-reduced-motion: reduce)").matches) document.startViewTransition(put);
  else put();
}

function settle(next: LookState, softly = false) {
  if (next === state) return;
  state = next;
  if (own) localStorage.setItem(keyOf(own), JSON.stringify(next));
  dress(softly);
  listeners.forEach((f) => f());
}

/** Keel may stay open from one day to the next. */
function newDay() {
  const before = painted;
  dress(true);
  // What looks at the state has to be told that the theme it has is another one.
  if (painted !== before) settle({ ...state });
}
document.addEventListener("visibilitychange", () => document.visibilityState === "visible" && newDay());
setInterval(newDay, 10 * 60_000);

/** The one of who is in, as this browser remembers it. */
export function openLook(id: string) {
  own = id;
  state = parse<LookState>(keyOf(id)) ?? NO_LOOK;
  dress(false);
}

const subscribe = (f: () => void) => {
  listeners.add(f);
  return () => void listeners.delete(f);
};
export const useLook = () => useSyncExternalStore(subscribe, () => state);
/** What there is to see around the page, if anything. Also before anyone gets in. */
export const useScene = () => useSyncExternalStore(subscribe, () => scene);

/** What the theme in use changes besides the colors, for what is not drawn with styles alone. */
export const useStyle = () => worn(useLook()).theme.style;

export function changeLook(pieces: Record<string, LookPiece | null>) {
  settle(change(state, pieces, Date.now()), true);
  void syncLook();
}

export const adorn = (on: boolean) => changeLook({ [ADORNMENTS]: on ? WITH_ADORNMENTS : null });

/** Turned on again, of each piece stays the most recent change, from here or from another device. */
export function followOthers(sync: boolean) {
  settle({ ...state, sync });
  if (sync) void syncLook();
}

export const isLookWaiting = () => pending(state).length > 0;

let running: Promise<void> | undefined;
let again = false;
/** Sends what changed here and takes what changed elsewhere. Out of reach, it waits for the next time. */
export function syncLook(): Promise<void> {
  again = true;
  return (running ??= rounds().finally(() => (running = undefined)));
}

async function rounds() {
  while (again) {
    again = false;
    if (!own || own !== ownerId() || !state.sync) return;
    const sent = state;
    const changes = toSend(sent, Date.now());
    try {
      const look = await (changes.length ? request<Look>("PUT", "/look", { changes }, PATIENCE) : request<Look>("GET", "/look", undefined, PATIENCE));
      settle(receive(state, sent, look.pieces), true);
    } catch {
      return;
    }
  }
}

/** Another tab of the same person. */
addEventListener("storage", (e) => {
  if (!own || e.key !== keyOf(own) || !e.newValue) return;
  state = parse<LookState>(e.key) ?? state;
  dress(false);
  listeners.forEach((f) => f());
});

const last = parse<Seen>(LAST);
if (last) paint(last);
