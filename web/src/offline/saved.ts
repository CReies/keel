import { hashKey, type QueryClient } from "@tanstack/react-query";
import { ApiError } from "../shared/lib/errors.ts";
import { request } from "../api/client.ts";
import type { Transaction } from "../api/types/Transaction";
import { isOnline, reportSeen } from "./connection.ts";
import { db, inOthers } from "./db.ts";
import { isStillHere } from "./owner.ts";

declare const __BUILD__: string;

const KEEP = 45 * 86_400_000;
/** Beyond this it is taken as out of reach. */
export const PATIENCE = 8_000;

// Logging out forgets everything: an answer on its way must not come back.
let generation = 0;

async function read(queryKey: readonly unknown[]): Promise<unknown> {
  try {
    const row = await db().saved.get(hashKey(queryKey));
    return row?.build === __BUILD__ ? row.data : undefined;
  } catch {
    // Nobody is in, or the browser has no database.
    return undefined;
  }
}

async function write(queryKey: readonly unknown[], data: unknown, born: number) {
  // From another tab the session may have been closed.
  if (born !== generation || !isStillHere()) return;
  const at = Date.now();
  reportSeen(at);
  try {
    await db().saved.put({ key: hashKey(queryKey), queryKey, data, at, build: __BUILD__ });
  } catch {
    // Without room or in a private window it just will not be available offline.
  }
}

export async function forgetSaved() {
  generation++;
  await db()
    .saved.clear()
    .catch(() => {});
}

/** On a shared device, of the others only stays what they have not sent. */
export const forgetOthers = (id: string) => inOthers(id, (d) => d.saved.clear()).catch(() => {});

/** Asks Keel and keeps the answer. Out of reach, the last one kept. */
export async function load<T>(queryKey: readonly unknown[], ask: string | (() => Promise<T>)): Promise<T> {
  const born = generation;
  const local = isOnline() ? undefined : await read(queryKey);
  if (local !== undefined) return local as T;
  try {
    const data = await (typeof ask === "string" ? request<T>("GET", ask, undefined, PATIENCE) : ask());
    void write(queryKey, data, born);
    return data;
  } catch (e) {
    if (e instanceof ApiError && e.code === "offline") {
      const last = await read(queryKey);
      if (last !== undefined) return last as T;
    }
    throw e;
  }
}

/** Shows what was kept while Keel answers. */
export async function hydrate(client: QueryClient) {
  try {
    const rows = await db().saved.toArray();
    const old = rows.filter((r) => r.build !== __BUILD__ || r.at < Date.now() - KEEP);
    await db().saved.bulkDelete(old.map((r) => r.key));
    for (const r of rows) {
      if (old.includes(r)) continue;
      // Old no matter how recent: opening or reloading Keel always asks again.
      client.setQueryData(r.queryKey, r.data, { updatedAt: 1 });
      reportSeen(r.at);
    }
  } catch {
    // Without a database in the browser, Keel works as always with a connection.
  }
}

export const RECENT = 400;
const RECENT_KEY = ["recent"];

export const loadRecent = () =>
  load<Transaction[]>(RECENT_KEY, async () => {
    const page = (before: string | null) =>
      request<{ transactions: Transaction[]; next: string | null }>("GET", `/transactions?limit=${RECENT / 2}${before ? `&before=${encodeURIComponent(before)}` : ""}`, undefined, PATIENCE);
    const first = await page(null);
    return first.next ? [...first.transactions, ...(await page(first.next)).transactions] : first.transactions;
  });

export const readRecent = async () => ((await read(RECENT_KEY)) as Transaction[] | undefined) ?? null;
