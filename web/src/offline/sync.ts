import { request } from "../api/client.ts";
import { accountsQuery, cardQuery, queryClient, usualQueries } from "../api/queries.ts";
import type { SessionStatus } from "../api/types/SessionStatus";
import { pluralize } from "../shared/money.ts";
import { notify } from "../shared/toasts.tsx";
import { isOnline, onConnection } from "./connection.ts";
import { areFilesWaiting, sendFiles } from "./files.ts";
import { isLookWaiting, syncLook } from "./look.ts";
import { flush, isSendable, onDrain, queued } from "./outbox.ts";
import { watchOwner } from "./owner.ts";
import { loadRecent, PATIENCE } from "./saved.ts";

const EVERY = 15_000;
const SETTLED = 4_000;
/** A single lost answer does not mean the network is gone. */
const SECOND_TRY = 500;

/** Sends what is waiting and then asks again for everything on screen: never the other way around, or it would count twice. */
let busy: Promise<void> | undefined;
let again = false;
function catchUp(): Promise<void> {
  // Something was left to be sent while it was already refreshing: it needs another round.
  again = true;
  return (busy ??= rounds().finally(() => (busy = undefined)));
}

async function rounds() {
  while (again) {
    again = false;
    const sent = await flush();
    if (isOnline()) await sendFiles();
    if (sent) notify(sent === 1 ? "1 movimiento enviado" : `${pluralize(sent, "movimiento")} enviados`);
    if (isOnline()) await queryClient.invalidateQueries();
  }
}

/** Whether Keel is back. The answer itself changes the connection. */
const ping = () => request<SessionStatus>("GET", "/session", undefined, PATIENCE).catch(() => {});

function check() {
  if (document.visibilityState === "hidden") return;
  if (!isOnline()) return void ping();
  if (isLookWaiting()) void syncLook();
  if (queued().some(isSendable) || areFilesWaiting()) void catchUp();
}

/** Keeps what is most used, seen or not, to have it without a connection. */
async function keep() {
  const active = queryClient.getQueryData<SessionStatus>(["session"])?.active;
  if (!active || !isOnline() || document.visibilityState === "hidden") return;
  const get = <T>(q: { queryKey: unknown[]; queryFn: () => Promise<T> }) => queryClient.fetchQuery({ ...q, staleTime: 30_000 }).catch(() => undefined);
  // One at a time: the server may be a small machine.
  const accounts = await get(accountsQuery());
  for (const q of usualQueries()) await get<unknown>(q);
  for (const a of accounts ?? []) if (a.kind === "card" && !a.archived) await get(cardQuery(a.id));
  await get({ queryKey: ["recent"], queryFn: loadRecent });
}

let timer: ReturnType<typeof setTimeout> | undefined;
function keepSoon() {
  clearTimeout(timer);
  timer = setTimeout(() => void keep(), SETTLED);
}

export function startSync() {
  watchOwner();
  onDrain(catchUp);
  onConnection((now, before) => {
    if (now.online && !before.online) {
      void catchUp().then(keepSoon);
      void syncLook();
    }
    if (!now.online && before.online) setTimeout(check, SECOND_TRY);
  });
  addEventListener("online", () => void ping());
  document.addEventListener("visibilitychange", () => {
    check();
    // It may have changed on another device.
    if (document.visibilityState === "visible" && isOnline()) void syncLook();
  });
  setInterval(check, EVERY);
  // After any write everything is asked again; what is not on screen, a moment later.
  queryClient.getMutationCache().subscribe((e) => e.type === "updated" && e.action.type === "success" && keepSoon());
  // The first time the session is known, and when it changes.
  let active: boolean | undefined;
  queryClient.getQueryCache().subscribe((e) => {
    if (e.type !== "updated" || e.query.queryKey[0] !== "session") return;
    const now = (e.query.state.data as SessionStatus | undefined)?.active;
    if (now && !active) {
      void syncLook();
      if (queued().some(isSendable) || areFilesWaiting()) void catchUp();
      keepSoon();
    }
    active = now;
  });
}
