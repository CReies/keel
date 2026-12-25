import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { reconcile } from "../services/accounts.ts";

export const useReconciliation = (account: string, date: string, balance: number | null) =>
  useQuery({
    queryKey: ["reconciliation", account, date, balance],
    queryFn: () => reconcile(account, date, balance),
    placeholderData: keepPreviousData,
  });
