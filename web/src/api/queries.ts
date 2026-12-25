import {
  QueryCache,
  QueryClient,
  keepPreviousData,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { useCallback } from "react";
import { withQueued } from "../offline/entries.ts";
import { useOutbox } from "../offline/outbox.ts";
import { filterRecent } from "../offline/filter.ts";
import { load, PATIENCE, readRecent } from "../offline/saved.ts";
import { receive } from "../offline/session.ts";
import { isOnline } from "../offline/connection.ts";
import { addDays, monthOffset, today } from "../shared/lib/dates.ts";
import { ApiError } from "../shared/lib/errors.ts";
import { request } from "./client.ts";
import type { BatchChange } from "./types/BatchChange";
import type { Reconciliation } from "./types/Reconciliation";
import type { ImportRecord } from "./types/ImportRecord";
import type { BackupFile } from "./types/BackupFile";
import type { Device } from "./types/Device";
import type { User } from "./types/User";
import type { BudgetMonth } from "./types/BudgetMonth";
import type { GoalList } from "./types/GoalList";
import type { Loan } from "./types/Loan";
import type { Category } from "./types/Category";
import type { Account } from "./types/Account";
import type { Calendar } from "./types/Calendar";
import type { AssetDetail } from "./types/AssetDetail";
import type { ExchangeRate } from "./types/ExchangeRate";
import type { Fund } from "./types/Fund";
import type { Portfolio } from "./types/Portfolio";
import type { CardSummary } from "./types/CardSummary";
import type { CardView } from "./types/CardView";
import type { Simulation } from "./types/Simulation";
import type { ScheduleDetail } from "./types/ScheduleDetail";
import type { ScheduleList } from "./types/ScheduleList";
import type { SessionStatus } from "./types/SessionStatus";
import type { TransactionFilter } from "./types/TransactionFilter";
import type { Transaction } from "./types/Transaction";
import type { TransactionPage } from "./types/TransactionPage";
import type { BatchResult } from "./types/BatchResult";
import type { CompareWith } from "./types/CompareWith";
import type { CurrencyTrend } from "./types/CurrencyTrend";
import type { Summary } from "./types/Summary";
import type { Suggestions } from "./types/Suggestions";

export const SOON_DAYS = 15;

const isLogicError = (e: unknown) => e instanceof ApiError && !["offline", "internal"].includes(e.code);

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    onError(e) {
      // The session expired, or it is of someone else now: it is queried again and the page starts over.
      if (e instanceof ApiError && ["no_session", "other_user"].includes(e.code)) {
        void queryClient.invalidateQueries({ queryKey: ["session"] });
      }
    },
  }),
  defaultOptions: {
    // The browser may believe there is no network and still reach the server: Keel finds out by asking.
    queries: { staleTime: 30_000, networkMode: "always", retry: (n, e) => !isLogicError(e) && n < 1 },
    mutations: { networkMode: "always" },
  },
});

/** Kept on this device to see it without a connection. */
const saved = <T>(queryKey: unknown[], path: string) => ({ queryKey, queryFn: () => load<T>(queryKey, path) });

export const useSession = () =>
  useQuery({
    queryKey: ["session"],
    queryFn: () => load<SessionStatus>(["session"], async () => receive(await request<SessionStatus>("GET", "/session", undefined, PATIENCE))),
  });

export const accountsQuery = () => saved<Account[]>(["accounts"], "/accounts");
/** With what is still to be sent already in their balances. */
export function useAccounts() {
  const queued = useOutbox();
  const select = useCallback((list: Account[]) => withQueued(list, queued, today()), [queued]);
  return useQuery({ ...accountsQuery(), select });
}

export const useCards = () =>
  useQuery(saved<CardSummary[]>(["cards"], "/cards"));

export const cardQuery = (id: string) => saved<CardView>(["card", id], `/cards/${id}`);
export const useCard = (id: string | undefined) =>
  useQuery({ ...cardQuery(id ?? ""), enabled: id !== undefined });

export const useSchedules = () =>
  useQuery(saved<ScheduleList>(["schedules"], "/schedules"));

export const useSchedule = (id: string) =>
  useQuery(saved<ScheduleDetail>(["schedule", id], `/schedules/${id}`));

export const useGoals = () =>
  useQuery(saved<GoalList>(["goals"], "/goals"));

export const budgetsQuery = (month: string) => saved<BudgetMonth>(["budgets", month], `/budgets?month=${month}`);
export const useBudgets = (month: string) =>
  useQuery({ ...budgetsQuery(month), placeholderData: keepPreviousData });

export const useLoans = () =>
  useQuery(saved<Loan[]>(["loans"], "/loans"));

export const useInvestments = () =>
  useQuery(saved<Portfolio>(["investments"], "/investments"));

export const useAsset = (id: string) =>
  useQuery(saved<AssetDetail>(["asset", id], `/assets/${id}`));

/** In force today or on a date. */
export const useRates = (date = "", enabled = true) =>
  useQuery({ ...saved<ExchangeRate[]>(["rates", date], `/rates${date && `?date=${date}`}`), enabled });

export const useFunds = (text: string) =>
  useQuery({
    queryKey: ["funds", text],
    queryFn: () => request<Fund[]>("GET", `/funds?text=${encodeURIComponent(text)}`),
    enabled: text.length > 2,
    placeholderData: keepPreviousData,
    staleTime: Infinity,
  });

export const useCalendar = (from: string, to: string) =>
  useQuery({ ...saved<Calendar>(["calendar", from, to], `/calendar?from=${from}&to=${to}`), placeholderData: keepPreviousData });

export const useSimulation = (id: string, p: { amount: number; date: string; target: string } | null) =>
  useQuery({
    queryKey: ["simulation", id, p],
    queryFn: () =>
      request<Simulation>("GET", `/cards/${id}/simulation?amount=${p!.amount}&date=${p!.date}${p!.target && `&target=${encodeURIComponent(p!.target)}`}`),
    enabled: p !== null,
    placeholderData: keepPreviousData,
  });

export const useCategories = () =>
  useQuery(saved<Category[]>(["categories"], "/categories"));

export const useSuggestions = () =>
  useQuery(saved<Suggestions>(["suggestions"], "/suggestions"));

export const summaryQuery = (from: string, to: string, compare: CompareWith) =>
  saved<Summary>(["summary", from, to, compare], `/summary?from=${from}&to=${to}&compare=${compare}`);
export const useSummary = (from: string, to: string, compare: CompareWith) =>
  useQuery({ ...summaryQuery(from, to, compare), placeholderData: keepPreviousData });

/** The twelve months that end in the one of `month`. */
export const trendsQuery = (month: string) => saved<CurrencyTrend[]>(["trends", month], `/trends?month=${month}`);
export const useTrends = (month: string) => useQuery({ ...trendsQuery(month), placeholderData: keepPreviousData });

/** What is due from today. Its key has no dates, to find it the next day without a connection. */
export const soonQuery = () => saved<Calendar>(["soon"], `/calendar?from=${today()}&to=${addDays(today(), SOON_DAYS)}`);
export const useSoon = () => useQuery(soonQuery());

/** Out of reach, the most recent ones kept here. They all fit in the first page. */
async function pageOf(q: URLSearchParams, filter: TransactionFilter, isNext: boolean): Promise<TransactionPage> {
  const kept = async (): Promise<TransactionPage | null> => {
    const list = await readRecent();
    const categories = queryClient.getQueryData<Category[]>(["categories"]) ?? [];
    return list && { transactions: isNext ? [] : filterRecent(list, filter, categories), next: null };
  };
  const local = isOnline() ? null : await kept();
  if (local) return local;
  try {
    return await request<TransactionPage>("GET", `/transactions?${q}`, undefined, PATIENCE);
  } catch (e) {
    const last = e instanceof ApiError && e.code === "offline" ? await kept() : null;
    if (last) return last;
    throw e;
  }
}

export const useTransactions = (filter: TransactionFilter) =>
  useInfiniteQuery({
    queryKey: ["transactions", filter],
    initialPageParam: null as string | null,
    queryFn({ pageParam }): Promise<TransactionPage> {
      const q = new URLSearchParams(Object.entries(filter).map(([k, v]) => [k, String(v)]));
      if (pageParam) q.set("before", pageParam);
      return pageOf(q, filter, pageParam !== null);
    },
    getNextPageParam: (p) => p.next,
    placeholderData: keepPreviousData,
  });

export const useReconciliation = (account: string, date: string, balance: number | null) =>
  useQuery({
    queryKey: ["reconciliation", account, date, balance],
    queryFn: () => request<Reconciliation>("GET", `/accounts/${account}/reconciliation?date=${date}${balance === null ? "" : `&balance=${balance}`}`),
    placeholderData: keepPreviousData,
  });

export const useImports = () =>
  useQuery({ queryKey: ["imports"], queryFn: () => request<ImportRecord[]>("GET", "/imports") });

export const useBackups = () =>
  useQuery({ queryKey: ["backups"], queryFn: () => request<BackupFile[]>("GET", "/backups") });

/** The phones and browsers where this user is in. */
export const useSessions = () =>
  useQuery({ queryKey: ["sessions"], queryFn: () => request<Device[]>("GET", "/sessions") });

/** Only for the administrator. */
export const useUsers = (enabled = true) =>
  useQuery({ queryKey: ["users"], queryFn: () => request<User[]>("GET", "/users"), enabled });

/** What is worth keeping even if it was not seen, besides the accounts. */
export const usualQueries = () => {
  const month = monthOffset(today(), 0);
  return [
    ...["categories", "suggestions", "cards", "schedules", "goals", "loans", "investments"].map((k) => saved([k], `/${k}`)),
    soonQuery(),
    budgetsQuery(month),
    summaryQuery(month, addDays(monthOffset(month, 1), -1), "previous"),
    trendsQuery(month),
  ];
};

/** Writes and refreshes everything: a transaction changes balances, summary and lists at once. */
export function useWrite<E, R>(fn: (input: E) => Promise<R>) {
  const c = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => c.invalidateQueries() });
}

export const applyBatch = (transactions: Transaction[], change: BatchChange) =>
  request<BatchResult>("POST", "/transactions/batch", {
    transactions: transactions.map(({ id, version }) => ({ id, version })),
    change,
  });

export const restore = (ids: string[]) => request<BatchResult>("POST", "/transactions/restore", { ids });
