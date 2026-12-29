import { useMemo } from "react";
import { asView, useQueuedFiles } from "../../../infrastructure/offline/files.ts";
import { keepMine, keepTheirs } from "../../../infrastructure/offline/outbox.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import type { NewFile, Queued } from "../../../shared/lib/pending.ts";
import type { Transaction } from "../../../api/types/transactions/Transaction";

export { changeFiles } from "../../../infrastructure/offline/files.ts";
export { discard, isSendable, takeBack, useOutbox } from "../../../infrastructure/offline/outbox.ts";
export { useConnection } from "../../../infrastructure/offline/connection.ts";
export { RECENT } from "../../../infrastructure/storage/saved.ts";
export { update, useInstalled } from "../../../infrastructure/worker.ts";

export const useResolveConflict = (q: Queued) => useWrite((mine: boolean) => (mine ? keepMine(q) : keepTheirs(q)));

export function useAttachments(tx: Transaction | undefined, added: NewFile[], removed: string[]) {
  const pending = useQueuedFiles(tx?.id);
  return useMemo(() => {
    // One that arrives while the form is open is in both places for a moment.
    const local = [...pending, ...added].map((f) => ({ ...asView(f), blob: f.blob }));
    const all = [...(tx?.files ?? []), ...local];
    return all.filter((f, i) => !removed.includes(f.id) && all.findIndex((o) => o.id === f.id) === i);
  }, [tx, pending, added, removed]);
}
