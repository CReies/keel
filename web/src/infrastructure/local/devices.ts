import { useSyncExternalStore } from "react";
import { currentToken, forgetToken } from "../drive/google.ts";
import { isMember, onWrite, synchronize } from "./keel.ts";

/**
 * How this device is with the others. `alone`: it does not share. `login`: Google has to be entered again.
 * `taken`: Drive has another phrase, and this device has to enter with it. `erased`: another device deleted everything from there.
 */
export type Phase = "alone" | "saved" | "pending" | "syncing" | "login" | "offline" | "full" | "waiting" | "taken" | "erased" | "newer" | "failed";
/** `isKnown`: it was already asked whether this device shares. */
export type Devices = { phase: Phase; isKnown: boolean; hasUnsent: boolean; at?: number };

const SOON = 4000;
const RETRY = 60_000;

let now: Devices = { phase: "alone", isKnown: false, hasUnsent: false };
const listeners = new Set<() => void>();
function set(next: Partial<Devices>) {
  now = { ...now, ...next };
  listeners.forEach((f) => f());
}
export const useDevices = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => now,
  );

let refresh = () => {};
let timer: ReturnType<typeof setTimeout> | undefined;
function later(ms: number) {
  clearTimeout(timer);
  timer = setTimeout(() => void syncNow(), ms);
}

/** The ones that Drive or Keel say with one word. */
const PHASES: Record<string, Phase> = { login: "login", offline: "offline", full: "full", taken: "taken", erased: "erased", newer: "newer", alone: "alone" };

/** Each write counts: what is written while it uploads is still unsent when it ends. */
let writes = 0;
let running: Promise<void> | undefined;
export const syncNow = () => (running ??= run().finally(() => (running = undefined)));

async function run() {
  if (now.phase === "alone") return;
  const token = currentToken();
  if (!token) return set({ phase: "login" });
  const seen = writes;
  set({ phase: "syncing" });
  try {
    const { received, waiting } = await synchronize(token);
    if (received) refresh();
    const hasUnsent = writes !== seen;
    const phase = hasUnsent ? "pending" : "saved";
    set({ phase: waiting ? "waiting" : phase, hasUnsent, at: Date.now() });
    if (hasUnsent) later(SOON);
    else if (waiting) later(RETRY);
  } catch (e) {
    const phase = PHASES[(e as Error).message] ?? "failed";
    if (phase === "login") forgetToken();
    set({ phase });
    if (phase === "offline" || phase === "failed") later(RETRY);
  }
}

/** This device just began to share, or entered with the others. */
export async function shareFromNow() {
  set({ phase: "pending", hasUnsent: true });
  await syncNow();
}

/**
 * Whether this device shares may have changed without it being asked here: a copy that was put back is of no device,
 * and a tab that takes Keel from another one could not know it until then.
 */
export async function checkDevice() {
  const isSharing = await isMember().catch(() => undefined);
  if (isSharing === undefined || isSharing === (now.phase !== "alone")) return;
  set(isSharing ? { phase: "login" } : { phase: "alone", hasUnsent: false });
}

export async function startDevices(onReceived: () => void) {
  refresh = onReceived;
  onWrite(() => {
    writes++;
    if (now.phase === "alone") return;
    set({ hasUnsent: true, ...(now.phase === "saved" && { phase: "pending" }) });
    if (currentToken()) later(SOON);
  });
  // What is unsent stays in the device, but the others do not have it.
  addEventListener("beforeunload", (e) => {
    if (now.phase !== "alone" && now.hasUnsent) e.preventDefault();
  });
  document.addEventListener("visibilitychange", () => {
    if (currentToken()) void syncNow();
  });
  addEventListener("online", () => void syncNow());
  await checkDevice();
  set({ isKnown: true });
}
