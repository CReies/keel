import { useSyncExternalStore } from "react";

/** The service worker opens Keel without a connection. It only exists over HTTPS or on the same computer. */
export type Installed = "unavailable" | "preparing" | "ready" | "outdated";

let state: Installed = import.meta.env.PROD && "serviceWorker" in navigator ? "preparing" : "unavailable";
const listeners = new Set<() => void>();
function set(now: Installed) {
  state = now;
  listeners.forEach((f) => f());
}

export const useInstalled = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => state,
  );

let waiting: ServiceWorker | undefined;
/** Moves to the new version. The page reloads once the new worker takes over. */
export function update() {
  navigator.serviceWorker.addEventListener("controllerchange", () => location.reload(), { once: true });
  waiting?.postMessage({ type: "SKIP_WAITING" });
}

export async function startWorker() {
  if (state === "unavailable") return;
  try {
    const registration = await navigator.serviceWorker.register("/sw.js");
    const outdated = (w: ServiceWorker) => {
      waiting = w;
      set("outdated");
    };
    if (registration.waiting && navigator.serviceWorker.controller) outdated(registration.waiting);
    else if (registration.active) set("ready");
    registration.addEventListener("updatefound", () => {
      const next = registration.installing;
      next?.addEventListener("statechange", () => {
        if (next.state === "installed" && navigator.serviceWorker.controller) outdated(next);
        else if (next.state === "activated") set("ready");
      });
    });
    // An installed app may stay open for days.
    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible") void registration.update().catch(() => {});
      // Out of sight and with nothing half written, nobody notices the change.
      else if (state === "outdated" && !document.querySelector("[role=dialog]")) update();
    });
    // The browser does not throw away what is waiting to be sent if space runs low.
    void navigator.storage?.persist?.();
  } catch {
    set("unavailable");
  }
}
