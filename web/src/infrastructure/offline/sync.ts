import { areFilesWaiting, sendFiles } from "./files.ts";
import { request, PATIENCE } from "../http/client.ts";
import { queryClient } from "../query/client.ts";
import type { SessionStatus } from "../../api/types/session/SessionStatus";
import { pluralize } from "../../shared/lib/money/money.ts";
import { notify } from "../../shared/lib/toasts.ts";
import { isOnline, onConnection } from "./connection.ts";
import { flush, isSendable, onDrain, queued } from "./outbox.ts";
import { watchOwner } from "../storage/owner.ts";

const EVERY = 15_000;
const SETTLED = 4_000;
/** A single lost answer does not mean the network is gone. */
const SECOND_TRY = 500;

/** What the features add to it. */
type Parts = {
  /** Keeps what is most used, to have it without a connection. */
  keep: () => Promise<void>;
  /** What each person chose for how Keel looks, that goes apart from the transactions. */
  look: { isWaiting: () => boolean; sync: () => Promise<void> };
};
let parts: Parts;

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
  if (parts.look.isWaiting()) void parts.look.sync();
  if (queued().some(isSendable) || areFilesWaiting()) void catchUp();
}

let timer: ReturnType<typeof setTimeout> | undefined;
function keepSoon() {
  clearTimeout(timer);
  timer = setTimeout(() => void parts.keep(), SETTLED);
}

export function startSync(p: Parts) {
  parts = p;
  watchOwner();
  onDrain(catchUp);
  onConnection((now, before) => {
    if (now.online && !before.online) {
      void catchUp().then(keepSoon);
      void parts.look.sync();
    }
    if (!now.online && before.online) setTimeout(check, SECOND_TRY);
  });
  addEventListener("online", () => void ping());
  document.addEventListener("visibilitychange", () => {
    check();
    // It may have changed on another device.
    if (document.visibilityState === "visible" && isOnline()) void parts.look.sync();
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
      void parts.look.sync();
      if (queued().some(isSendable) || areFilesWaiting()) void catchUp();
      keepSoon();
    }
    active = now;
  });
}
