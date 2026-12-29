import { liveQuery } from "dexie";
import { useSyncExternalStore } from "react";
import { ApiError } from "../../shared/lib/errors.ts";
import { request, PATIENCE } from "../http/client.ts";
import type { BatchResult } from "../../api/types/transactions/BatchResult";
import type { Transaction } from "../../api/types/transactions/Transaction";
import type { TransactionInput } from "../../api/types/transactions/TransactionInput";
import { newId } from "../../shared/lib/id.ts";
import { isOnline } from "./connection.ts";
import { db, type Queued } from "../storage/db.ts";

/**
 * What is recorded without a connection waits here and is sent later with the identifier it was born with.
 * Keel saves each identifier once, so sending it again, from here or from another tab, never repeats it.
 */
let list: Queued[] = [];
const listeners = new Set<() => void>();

/** Finishes when it knows what there is. */
export const watchOutbox = () =>
  new Promise<void>((ready) => {
    liveQuery(() => db().outbox.toArray()).subscribe({
      next(rows) {
        list = rows;
        listeners.forEach((f) => f());
        ready();
      },
      error: () => ready(),
    });
  });

export const queued = () => list;
export const useOutbox = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    queued,
  );

export const codeOf = (e: unknown) => (e instanceof ApiError ? e.code : undefined);

/** It was changed in Keel after arriving: which one stays is decided by the user. */
class Conflict extends Error {
  constructor(readonly theirs: Transaction) {
    super("conflict");
  }
}

const get = (id: string) => request<Transaction>("GET", `/transactions/${id}`, undefined, PATIENCE);
const put = (d: TransactionInput, version: number) => request<Transaction>("PUT", `/transactions/${d.id}`, { ...d, version }, PATIENCE);

/** `null` if it had arrived and was deleted there. */
async function send(d: TransactionInput): Promise<Transaction | null> {
  try {
    try {
      return await request<Transaction>("POST", "/transactions", d, PATIENCE);
    } catch (e) {
      if (codeOf(e) !== "transaction_already_saved") throw e;
      // It had arrived without us knowing and was corrected here. If nobody touched it there, this one wins.
      const theirs = await get(d.id);
      if (theirs.version > 1) throw new Conflict(theirs);
      return await put(d, theirs.version);
    }
  } catch (e) {
    if (codeOf(e) === "transaction_not_found") return null;
    throw e;
  }
}

/** Nothing is wrong with it: it has to wait for Keel, or for its owner to come back. */
export const isWorthWaiting = (e: unknown) => ["offline", "no_session", "other_user"].includes(codeOf(e) ?? "");

/** Records in Keel or, out of reach, on this device. */
export async function record(input: TransactionInput): Promise<Transaction | "queued"> {
  let attempted = false;
  if (isOnline()) {
    try {
      const saved = await send(input);
      if (saved) return saved;
    } catch (e) {
      if (!isWorthWaiting(e)) throw e;
      attempted = true;
    }
  }
  await db().outbox.put({ id: input.id, input, revision: newId(), attempted });
  void drain();
  return "queued";
}

/** Corrects one that is waiting. */
export async function rewrite(input: TransactionInput): Promise<"queued"> {
  await db().transaction("rw", db().outbox, async () => {
    // If it left while it was being edited, it is not here anymore: it counts as sent.
    const attempted = (await db().outbox.get(input.id))?.attempted ?? true;
    await db().outbox.put({ id: input.id, input, revision: newId(), attempted });
  });
  void drain();
  return "queued";
}

export async function discard(id: string) {
  await db().transaction("rw", db().outbox, async () => {
    const row = await db().outbox.get(id);
    if (row?.attempted) await db().outbox.put({ id, input: row.input, revision: newId(), attempted: true, discarded: true });
    else await db().outbox.delete(id);
  });
  await db().files.where({ transaction_id: id }).delete();
  void drain();
}

/** Undoes one just recorded, even if it left in the meantime. */
export async function takeBack(input: TransactionInput) {
  if (!(await db().outbox.get(input.id))) await db().outbox.put({ id: input.id, input, revision: newId(), attempted: true });
  await discard(input.id);
}

export const keepTheirs = (q: Queued) => settle(q);

export async function keepMine(q: Queued) {
  try {
    await put(q.input, q.theirs!.version);
  } catch (e) {
    const code = codeOf(e);
    if (code === "transaction_changed") return db().outbox.update(q.id, { theirs: await get(q.id) });
    if (code !== "transaction_not_found") throw e;
  }
  return settle(q);
}

/** Forgets it, unless it was edited while it was on its way. */
const settle = (q: Queued) =>
  db().transaction("rw", db().outbox, async () => {
    if ((await db().outbox.get(q.id))?.revision === q.revision) await db().outbox.delete(q.id);
  });

const fail = (q: Queued, change: Partial<Queued>) =>
  db().transaction("rw", db().outbox, async () => {
    if ((await db().outbox.get(q.id))?.revision === q.revision) await db().outbox.update(q.id, change);
  });

/** What to do with what is waiting. The synchronization also refreshes the screen. */
let drain: () => Promise<unknown> = () => flush();
export const onDrain = (f: typeof drain) => void (drain = f);
export const resend = () => void drain();

let running: Promise<number> | undefined;
/** Sends what is waiting, in order. Answers how many arrived. */
export const flush = () => (running ??= run().catch(() => 0).finally(() => (running = undefined)));

export const isSendable = (q: Queued) => q.discarded || (!q.error && !q.theirs);

async function run(): Promise<number> {
  let sent = 0;
  const seen = new Set<string>();
  for (;;) {
    // Read again each time: something may be recorded or corrected while sending.
    const q = (await db().outbox.toArray()).find((x) => isSendable(x) && !seen.has(x.revision));
    if (!q) return sent;
    seen.add(q.revision);
    try {
      await db().outbox.update(q.id, { attempted: true });
      const saved = await send(q.input);
      if (q.discarded && saved) {
        await request<BatchResult>("POST", "/transactions/batch", { transactions: [{ id: q.id, version: saved.version }], change: { action: "delete" } }, PATIENCE);
      }
      await settle(q);
      if (!q.discarded) sent++;
    } catch (e) {
      const known = e instanceof ApiError && e.detail;
      if (isWorthWaiting(e) || (!known && !(e instanceof Conflict)) || codeOf(e) === "internal") return sent;
      // If it never got in, or someone changed it there, there is nothing of ours to remove.
      if (q.discarded) await settle(q);
      else if (e instanceof Conflict) await fail(q, { theirs: e.theirs });
      else if (known) await fail(q, { error: known });
    }
  }
}
