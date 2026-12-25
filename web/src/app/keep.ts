import { accountsQuery, cardQuery, usualQueries } from "../api/queries.ts";
import { queryClient } from "../infrastructure/query/client.ts";
import type { SessionStatus } from "../api/types/SessionStatus";
import { isOnline } from "../infrastructure/offline/connection.ts";
import { loadRecent } from "../infrastructure/storage/saved.ts";

/** Keeps what is most used, seen or not, to have it without a connection. */
export async function keep() {
  const active = queryClient.getQueryData<SessionStatus>(["session"])?.active;
  if (!active || !isOnline() || document.visibilityState === "hidden") return;
  const get = <T>(q: { queryKey: unknown[]; queryFn: () => Promise<T> }) => queryClient.fetchQuery({ ...q, staleTime: 30_000 }).catch(() => undefined);
  // One at a time: the server may be a small machine.
  const accounts = await get(accountsQuery());
  for (const q of usualQueries()) await get<unknown>(q);
  for (const a of accounts ?? []) if (a.kind === "card" && !a.archived) await get(cardQuery(a.id));
  await get({ queryKey: ["recent"], queryFn: loadRecent });
}
