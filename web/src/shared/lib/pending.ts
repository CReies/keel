import type { ErrorCode } from "../../api/types/shared/ErrorCode";
import type { Transaction } from "../../api/types/transactions/Transaction";
import type { TransactionInput } from "../../api/types/transactions/TransactionInput";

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
