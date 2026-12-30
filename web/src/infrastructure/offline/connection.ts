import { useSyncExternalStore } from "react";
import { isLocal } from "../../shared/lib/edition.ts";

/** Whether Keel answers. The phone may have a network and still not reach the server. */
export interface Connection {
  online: boolean;
  /** When the data on screen was last asked to Keel, in milliseconds. */
  seenAt: number;
}

let state: Connection = { online: isLocal || navigator.onLine, seenAt: 0 };
const listeners = new Set<(now: Connection, before: Connection) => void>();

function set(change: Partial<Connection>) {
  const before = state;
  state = { ...state, ...change };
  if (state.online !== before.online || state.seenAt !== before.seenAt) listeners.forEach((f) => f(state, before));
}

export const isOnline = () => state.online;
export const reportOnline = (online: boolean) => set({ online });
export const reportSeen = (at: number) => set({ seenAt: Math.max(at, state.seenAt) });

export function onConnection(f: (now: Connection, before: Connection) => void) {
  listeners.add(f);
  return () => void listeners.delete(f);
}

export const useConnection = () => useSyncExternalStore(onConnection, () => state);

// Without a server there is nobody to lose.
if (!isLocal) addEventListener("offline", () => reportOnline(false));
