import { useSyncExternalStore } from "react";

/** Preference of this device. Holds no financial data. */
export function createPreference<T extends string>(key: string, valid: readonly [T, ...T[]], apply: (v: T) => void) {
  const listeners = new Set<() => void>();
  const saved = localStorage.getItem(key) as T | null;
  let value: T = saved && valid.includes(saved) ? saved : valid[0];
  apply(value);
  const set = (v: T) => {
    value = v;
    localStorage.setItem(key, v);
    apply(v);
    listeners.forEach((f) => f());
  };
  const subscribe = (f: () => void) => {
    listeners.add(f);
    return () => listeners.delete(f);
  };
  return [() => useSyncExternalStore(subscribe, () => value), set, () => value] as const;
}
