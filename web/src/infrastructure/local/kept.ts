/** Without this promise, a browser that runs out of space may delete what Keel has. */
let asked = false;

export const isKept = () => navigator.storage.persisted();
export const askToKeep = () => navigator.storage.persist();

/** Some browsers ask the person, so it waits until there is something to lose. */
export function keepOnce() {
  if (asked) return;
  asked = true;
  void askToKeep().catch(() => {});
}
