import { Dexie, type EntityTable } from "dexie";
import type { ErrorCode } from "../api/types/ErrorCode";
import type { Transaction } from "../api/types/Transaction";
import type { TransactionInput } from "../api/types/TransactionInput";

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

export const db = new Dexie("keel") as Dexie & {
  saved: EntityTable<Saved, "key">;
  outbox: EntityTable<Queued, "id">;
};

db.version(1).stores({ saved: "key", outbox: "id" });
