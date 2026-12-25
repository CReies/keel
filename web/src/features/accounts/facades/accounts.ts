import { useQuery } from "@tanstack/react-query";
import { useCallback } from "react";
import type { Account } from "../../../api/types/Account";
import { useOutbox } from "../../../infrastructure/offline/outbox.ts";
import { saved } from "../../../infrastructure/query/saved.ts";
import { withQueued } from "../../../offline/entries.ts";
import { today } from "../../../shared/lib/dates.ts";
import { listAccounts } from "../services/accounts.ts";

export const accountsQuery = () => saved(["accounts"], listAccounts);
/** With what is still to be sent already in their balances. */
export function useAccounts() {
  const queued = useOutbox();
  const select = useCallback((list: Account[]) => withQueued(list, queued, today()), [queued]);
  return useQuery({ ...accountsQuery(), select });
}
