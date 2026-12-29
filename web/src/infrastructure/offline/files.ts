import { liveQuery } from "dexie";
import { useMemo, useSyncExternalStore } from "react";
import { ApiError } from "../../shared/lib/errors.ts";
import { request } from "../http/client.ts";
import type { FileView } from "../../api/types/transactions/FileView";
import type { Transaction } from "../../api/types/transactions/Transaction";
import { notifyError } from "../../shared/lib/toasts.ts";
import { db, type NewFile, type QueuedFile } from "../storage/db.ts";
import { codeOf, isWorthWaiting, resend } from "./outbox.ts";
import { tr } from "../../shared/language/tr.ts";

/** A photo of the phone, on a slow network. */
const PATIENCE = 90_000;

/**
 * What is attached to a transaction waits here until Keel has it, with or without a connection. Like a transaction,
 * each file has its identifier from the start, and sending it again never repeats it.
 */
let list: QueuedFile[] = [];
const listeners = new Set<() => void>();

/** Finishes when it knows what there is. */
export const watchFiles = () =>
  new Promise<void>((ready) => {
    liveQuery(() => db().files.toArray()).subscribe({
      next(rows) {
        list = rows;
        listeners.forEach((f) => f());
        ready();
      },
      error: () => ready(),
    });
  });

export const areFilesWaiting = () => list.length > 0;

/** The files of a transaction that Keel does not have yet. */
export function useQueuedFiles(transaction: string | undefined): QueuedFile[] {
  const all = useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => list,
  );
  return useMemo(() => all.filter((f) => f.transaction_id === transaction), [all, transaction]);
}

const put = (transaction: string, added: NewFile[]) => db().files.bulkPut(added.map((f) => ({ ...f, transaction_id: transaction })));

/**
 * While a new transaction is being saved, so that they are not lost if the page closes on the way. If it is never saved,
 * they are forgotten.
 */
export const holdFiles = (transaction: string, added: NewFile[]) => (added.length ? put(transaction, added).then(() => {}, () => {}) : Promise.resolve());

/** Once the transaction is saved, here or in Keel. */
export async function changeFiles(transaction: string, added: NewFile[], removed: string[]) {
  if (!added.length && !removed.length) return;
  try {
    await put(transaction, added);
    for (const id of removed) {
      if (await db().files.get(id)) await db().files.delete(id);
      else await request<Transaction>("DELETE", `/transactions/${transaction}/files/${id}`);
    }
  } catch (e) {
    notifyError(e instanceof ApiError ? new ApiError(e.code, tr("El movimiento se guardó, pero no el cambio de sus adjuntos. {message}", { message: e.message })) : e);
  }
  resend();
}

export const asView = (f: NewFile): FileView => ({ id: f.id, name: f.name, mime: f.blob.type, size: f.blob.size });

let running: Promise<void> | undefined;
/** After the transactions: without its transaction, Keel does not know where a file goes. */
export const sendFiles = () => (running ??= run().catch(() => {}).finally(() => (running = undefined)));

async function run() {
  const waiting = new Set((await db().outbox.toArray()).map((q) => q.id));
  for (const f of await db().files.toArray()) {
    if (waiting.has(f.transaction_id)) continue;
    const form = new FormData();
    form.set("id", f.id);
    form.set("file", f.blob, f.name);
    try {
      await request<Transaction>("POST", `/transactions/${f.transaction_id}/files`, form, PATIENCE);
    } catch (e) {
      if (isWorthWaiting(e) || !(e instanceof ApiError && e.detail) || codeOf(e) === "internal") return;
      // Without its transaction there is nothing to say: it was deleted.
      if (codeOf(e) !== "transaction_not_found") notifyError(new ApiError(e.code, tr("No se pudo adjuntar {name}. {message}", { name: f.name, message: e.message })));
    }
    await db().files.delete(f.id);
  }
}
