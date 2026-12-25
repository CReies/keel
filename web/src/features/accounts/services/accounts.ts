import type { Account } from "../../../api/types/Account";
import type { Reconciliation } from "../../../api/types/Reconciliation";
import { read, request } from "../../../infrastructure/http/client.ts";

export const listAccounts = () => read<Account[]>("/accounts");
export const reconcile = (id: string, date: string, balance: number | null) =>
  request<Reconciliation>("GET", `/accounts/${id}/reconciliation?date=${date}${balance === null ? "" : `&balance=${balance}`}`);
