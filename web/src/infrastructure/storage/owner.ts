/**
 * Whose data this page shows. A page has at most one owner in its whole life: when someone else gets in, it
 * starts over with nothing in memory. The browser also remembers it, to open without a connection and
 * so that the other tabs find out.
 */
const KEY = "keel-user";
let owner: string | undefined;

export const ownerId = () => owner;
export const remembered = () => localStorage.getItem(KEY) ?? undefined;

export function own(id: string) {
  owner = id;
  localStorage.setItem(KEY, id);
}

/** Leaves the device to whoever is next, or to nobody. */
export function handOver(id: string | undefined) {
  if (id) localStorage.setItem(KEY, id);
  else localStorage.removeItem(KEY);
}

/** Someone else, or nobody, may be using the browser from another tab. */
export const isStillHere = () => remembered() === owner;

/** Never answers: the page is on its way out, and nothing else has to happen in it. */
export function startOver(): Promise<never> {
  // What was on screen is not seen while the page changes.
  document.body.hidden = true;
  // To the start: the address may point to something of the person before.
  location.replace("/");
  return new Promise(() => {});
}

/** A tab may be asleep when the user changes: it also looks when it wakes up. */
export function watchOwner() {
  const look = () => {
    if (!isStillHere()) void startOver();
  };
  addEventListener("storage", look);
  addEventListener("pageshow", look);
  document.addEventListener("visibilitychange", look);
}
