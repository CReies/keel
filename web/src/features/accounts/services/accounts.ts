import type { AccountEdit } from "../../../api/types/accounts/AccountEdit";
import type { NewAccount } from "../../../api/types/accounts/NewAccount";
import type { Account } from "../../../api/types/accounts/Account";
import type { Reconciliation } from "../../../api/types/accounts/Reconciliation";
import { read, request } from "../../../infrastructure/http/client.ts";

export const listAccounts = () => read<Account[]>("/accounts");
export const reconcile = (id: string, date: string, balance: number | null) =>
  request<Reconciliation>("GET", `/accounts/${id}/reconciliation?date=${date}${balance === null ? "" : `&balance=${balance}`}`);

export const createAccount = (data: NewAccount) => request<Account>("POST", "/accounts", data);
export const editAccount = (id: string, data: AccountEdit) => request<Account>("PUT", `/accounts/${id}`, data);
export const closeAccount = (id: string, { date, balance }: { date: string; balance: number }) =>
  request<Account>("POST", `/accounts/${id}/closings`, { date, balance });
export const reopenAccount = (id: string, date: string) => request<Account>("DELETE", `/accounts/${id}/closings/${date}`);
