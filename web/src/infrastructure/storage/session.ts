import { watchFiles } from "../offline/files.ts";
import type { QueryClient } from "@tanstack/react-query";
import type { SessionStatus } from "../../api/types/session/SessionStatus";
import { adoptOld, openOwn } from "./db.ts";
import { watchOutbox } from "../offline/outbox.ts";
import { handOver, own, ownerId, remembered, startOver } from "./owner.ts";
import { forgetOthers, forgetSaved, hydrate } from "./saved.ts";

const openers: ((id: string) => void)[] = [];
/** What each part keeps of a person on this device opens with them, before anything is painted. */
export const onOpen = (f: (id: string) => void) => void openers.push(f);

async function open(id: string) {
  own(id);
  openOwn(id);
  for (const f of openers) f(id);
  await Promise.all([watchOutbox(), watchFiles()]);
}

/** What was seen the last time shows up at once, also without a connection. */
export async function resume(client: QueryClient) {
  const id = remembered();
  if (!id) return;
  await open(id);
  await hydrate(client);
}

let adopted = false;

/** What Keel says about the session goes through here before anything else sees it. */
export async function receive(s: SessionStatus): Promise<SessionStatus> {
  const user = s.active ? s.user : null;
  if (ownerId() && user?.id !== ownerId()) {
    // Closed, expired, revoked, or someone else got in: only what is waiting to be sent stays on the device.
    handOver(user?.id);
    await forgetSaved();
    return startOver();
  }
  if (user && !ownerId()) {
    await forgetOthers(user.id);
    await open(user.id);
  }
  if (user?.admin && !adopted) {
    adopted = true;
    await adoptOld();
  }
  return s;
}
