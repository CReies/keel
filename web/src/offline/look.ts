import { useSyncExternalStore } from "react";
import { request } from "../api/client.ts";
import type { Look } from "../api/types/Look";
import type { LookPiece } from "../api/types/LookPiece";
import { change, marksOf, NO_LOOK, pending, receive, toSend, variablesOf, worn, type LookState } from "../shared/look.ts";
import { paintPaper } from "../shared/store.ts";
import { THEMES, type Colors } from "../shared/themes.ts";
import { ownerId } from "./owner.ts";
import { PATIENCE } from "./saved.ts";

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

function parse<T>(key: string): T | undefined {
  try {
    return (JSON.parse(localStorage.getItem(key) ?? "null") as T | null) ?? undefined;
  } catch {
    return undefined;
  }
}

function paint(theme: string, colors: Colors) {
  const now = JSON.stringify({ theme, colors });
  painted = now;
  const t = THEMES.find((x) => x.id === theme) ?? THEMES[0];
  for (const [name, value] of Object.entries(marksOf(t))) {
    if (value) root.setAttribute(name, value);
    else root.removeAttribute(name);
  }
  for (const name of [...root.style]) if (name.startsWith("--")) root.style.removeProperty(name);
  for (const [name, value] of Object.entries(variablesOf(t, colors))) root.style.setProperty(name, value);
  paintPaper(t, colors);
  localStorage.setItem(LAST, now);
}

/** From one look to the other little by little, if the browser can and the person has not asked for less motion. */
function dress(softly: boolean) {
  const o = worn(state);
  // While it changes, the page does not answer: never for nothing.
  if (painted === JSON.stringify({ theme: o.theme.id, colors: o.colors })) return;
  const put = () => paint(o.theme.id, o.colors);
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

/** The one of who is in, as this browser remembers it. */
export function openLook(id: string) {
  own = id;
  state = parse<LookState>(keyOf(id)) ?? NO_LOOK;
  dress(false);
}

export const useLook = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => state,
  );

/** What the theme in use changes besides the colors, for what is not drawn with styles alone. */
export const useStyle = () => worn(useLook()).theme.style;

export function changeLook(pieces: Record<string, LookPiece | null>) {
  settle(change(state, pieces, Date.now()), true);
  void syncLook();
}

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

const last = parse<{ theme: string; colors: Colors }>(LAST);
if (last) paint(last.theme, last.colors);
