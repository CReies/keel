import { keepPreviousData, useInfiniteQuery, useQuery } from "@tanstack/react-query";
import type { Category } from "../../../api/types/categories/Category";
import type { TransactionFilter } from "../../../api/types/transactions/TransactionFilter";
import type { TransactionPage } from "../../../api/types/transactions/TransactionPage";
import { isOnline } from "../../../infrastructure/offline/connection.ts";
import { queryClient } from "../../../infrastructure/query/client.ts";
import { saved } from "../../../infrastructure/query/saved.ts";
import { readRecent } from "../../../infrastructure/storage/saved.ts";
import { filterRecent } from "../model/filter.ts";
import { ApiError } from "../../../shared/lib/errors.ts";
import { listTransactions, readSuggestions } from "../services/transactions.ts";

export const suggestionsQuery = () => saved(["suggestions"], readSuggestions);
export const useSuggestions = () => useQuery(suggestionsQuery());

/** The most recent ones kept here. They all fit in the first page. */
async function keptPage(filter: TransactionFilter, isNext: boolean): Promise<TransactionPage | null> {
  const list = await readRecent();
  const categories = queryClient.getQueryData<Category[]>(["categories"]) ?? [];
  return list && { transactions: isNext ? [] : filterRecent(list, filter, categories), next: null };
}

/** Out of reach, what is kept here. */
async function pageOf(filter: TransactionFilter, before: string | null): Promise<TransactionPage> {
  const local = isOnline() ? null : await keptPage(filter, before !== null);
  if (local) return local;
  try {
    return await listTransactions(filter, before);
  } catch (e) {
    const last = e instanceof ApiError && e.code === "offline" ? await keptPage(filter, before !== null) : null;
    if (last) return last;
    throw e;
  }
}

export const useTransactions = (filter: TransactionFilter) =>
  useInfiniteQuery({
    queryKey: ["transactions", filter],
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => pageOf(filter, pageParam),
    getNextPageParam: (p) => p.next,
    placeholderData: keepPreviousData,
  });
