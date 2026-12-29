import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import { useOutbox } from "../../../infrastructure/offline/outbox.ts";
import { load, readRecent } from "../../../infrastructure/storage/saved.ts";
import { ApiError } from "../../../shared/lib/errors.ts";
import { withWaitingBetween } from "../model/entries.ts";
import { filterRecent } from "../model/filter.ts";
import { listBetween } from "../services/transactions.ts";

/** Out of reach and without having seen those dates, what there is among the most recent ones. */
async function between(from: string, to: string) {
  try {
    return await load(["between", from, to], () => listBetween(from, to));
  } catch (e) {
    const recent = e instanceof ApiError && e.code === "offline" ? await readRecent() : null;
    if (!recent) throw e;
    return filterRecent(recent, { from, to }, []);
  }
}

/** Every transaction of some dates, with those still to be sent. */
export function useTransactionsBetween(from: string, to: string) {
  const q = useQuery({ queryKey: ["between", from, to], queryFn: () => between(from, to), placeholderData: keepPreviousData });
  const queued = useOutbox();
  const data = useMemo(() => q.data && withWaitingBetween(q.data, queued, from, to), [q.data, queued, from, to]);
  return { ...q, data };
}
