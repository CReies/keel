import { Dexie, type EntityTable } from "dexie";
import type { ErrorCode } from "../../api/types/ErrorCode";
import type { Transaction } from "../../api/types/Transaction";
import type { TransactionInput } from "../../api/types/TransactionInput";

/** The last answer to a query, to see it without a connection. */
export interface Saved {
  key: string;
  queryKey: readonly unknown[];
  data: unknown;
  at: number;
  /** Another version of the web may expect another shape. */
  build: string;
}

/** A transaction recorded here that Keel has not confirmed. */
export interface Queued {
  id: string;
  input: TransactionInput;
  /** Changes on every edit: what was sent is only forgotten if it is still the same. */
  revision: string;
  /** It may have arrived even if no answer did. */
  attempted: boolean;
  /** Removed here. If it had arrived, it is deleted there too. */
  discarded?: boolean;
  /** Keel rejected it: it waits for a correction. */
  error?: ErrorCode;
  /** The one Keel has, if it was changed there meanwhile. */
  theirs?: Transaction;
}

/** A file for a transaction, that Keel does not have yet. */
export interface QueuedFile {
  id: string;
  transaction_id: string;
  name: string;
  blob: Blob;
}

/** Before knowing its transaction. */
export type NewFile = Omit<QueuedFile, "transaction_id">;

type Database = Dexie & {
  saved: EntityTable<Saved, "key">;
  outbox: EntityTable<Queued, "id">;
  files: EntityTable<QueuedFile, "id">;
};

/** From when there was a single user. It does not say whose it is, but there was only one: the administrator. */
const OLD = "keel";

function databaseOf(name: string) {
  const d = new Dexie(name) as Database;
  d.version(1).stores({ saved: "key", outbox: "id" });
  d.version(2).stores({ files: "id, transaction_id" });
  return d;
}

let own: Database | undefined;

/** Each person has their own database on the device, as in Keel. */
export const openOwn = (id: string) => void (own = databaseOf(`${OLD}-${id}`));

/** The one of the user of this page. */
export function db(): Database {
  if (!own) throw new Error("nobody is in");
  return own;
}

/** The other databases of this device, closed when it finishes. */
export async function inOthers(id: string, visit: (d: Database) => Promise<unknown>) {
  for (const name of await Dexie.getDatabaseNames()) {
    if (name === `${OLD}-${id}` || (name !== OLD && !name.startsWith(`${OLD}-`))) continue;
    const d = databaseOf(name);
    await visit(d).catch(() => {});
    d.close();
  }
}

/** Only the administrator takes what was waiting to be sent from before there were more users. */
export async function adoptOld() {
  try {
    if (!(await Dexie.exists(OLD))) return;
    const old = databaseOf(OLD);
    const rows = await old.outbox.toArray();
    // First here and then not there: if it stops halfway it is repeated, and Keel saves each one once.
    // A tab of the version before may have tried to send it with the session of someone else.
    await db().outbox.bulkPut(rows.map(({ error, ...q }) => (error && error.code !== "other_user" ? { ...q, error } : q)));
    await old.outbox.bulkDelete(rows.map((q) => q.id));
    await old.saved.clear();
    old.close();
  } catch {
    // It stays there, and it is tried again the next time Keel opens.
  }
}
