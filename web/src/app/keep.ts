import { accountsQuery } from "../features/accounts/facades/accounts.ts";
import { budgetsQuery } from "../features/budgets/facades/budgets.ts";
import { cardQuery, cardsQuery } from "../features/cards/facades/cards.ts";
import { categoriesQuery } from "../features/categories/facades/categories.ts";
import { summaryQuery, trendsQuery } from "../features/dashboard/facades/summary.ts";
import { goalsQuery } from "../features/goals/facades/goals.ts";
import { investmentsQuery } from "../features/investments/facades/investments.ts";
import { loansQuery } from "../features/loans/facades/loans.ts";
import { soonQuery } from "../features/schedules/facades/calendar.ts";
import { regionQuery } from "../features/region/facades/region.ts";
import { schedulesQuery } from "../features/schedules/facades/schedules.ts";
import { suggestionsQuery } from "../features/transactions/facades/transactions.ts";
import { addDays, monthOffset, today } from "../shared/lib/dates.ts";
import { queryClient } from "../infrastructure/query/client.ts";
import type { SessionStatus } from "../api/types/session/SessionStatus";
import { isOnline } from "../infrastructure/offline/connection.ts";
import { loadRecent } from "../infrastructure/storage/saved.ts";

/** What is worth keeping even if it was not seen, besides the accounts. */
export const usualQueries = () => {
  const month = monthOffset(today(), 0);
  return [
    regionQuery(),
    categoriesQuery(),
    suggestionsQuery(),
    cardsQuery(),
    schedulesQuery(),
    goalsQuery(),
    loansQuery(),
    investmentsQuery(),
    soonQuery(),
    budgetsQuery(month),
    summaryQuery(month, addDays(monthOffset(month, 1), -1), "previous"),
    trendsQuery(month),
  ];
};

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
