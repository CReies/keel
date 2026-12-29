import type { Closing } from "../../../api/types/accounts/Closing";
import type { NewAccount } from "../../../api/types/accounts/NewAccount";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { useQuery } from "@tanstack/react-query";
import { useCallback } from "react";
import type { Account } from "../../../api/types/accounts/Account";
import { useOutbox } from "../../../infrastructure/offline/outbox.ts";
import { saved } from "../../../infrastructure/query/saved.ts";
import { withQueued } from "../../transactions/model/entries.ts";
import { today } from "../../../shared/lib/dates.ts";
import { listAccounts, createAccount, editAccount, closeAccount, reopenAccount } from "../services/accounts.ts";

export const accountsQuery = () => saved(["accounts"], listAccounts);
/** With what is still to be sent already in their balances. */
export function useAccounts() {
  const queued = useOutbox();
  const select = useCallback((list: Account[]) => withQueued(list, queued, today()), [queued]);
  return useQuery({ ...accountsQuery(), select });
}

export const useSaveAccount = (account: Account | undefined, data: NewAccount) =>
  useWrite((archived: boolean) => {
    if (!account) return createAccount(data);
    const { name, kind, charges_gmf } = data;
    return editAccount(account.id, { version: account.version, name, kind, charges_gmf, archived });
  });

export const useClosing = (id: string) => useWrite((c: { date: string; balance: number }) => closeAccount(id, c));
export const useReopen = (id: string) => useWrite((c: Closing) => reopenAccount(id, c.date));
