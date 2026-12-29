import { monthOffset } from "../../../shared/lib/dates.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { useTransactionsBetween } from "../../transactions/facades/between.ts";
import { entriesOf } from "../model/month.ts";
import { lastDayOf, shownEntries } from "../model/neighbours.ts";
import { useCalendar } from "./calendar.ts";

/** What is scheduled and what is recorded in a month, each asked on its own. */
function useAsked(month: string) {
  const to = lastDayOf(month);
  return { calendar: useCalendar(month, to), recorded: useTransactionsBetween(month, to) };
}

/**
 * A month with the days beside it. Those come from the months before and after, asked as when they are shown: going
 * there finds them ready. If one of them fails, the shown month is not affected.
 */
export function useMonth(month: string) {
  const main = useAsked(month);
  const before = useAsked(monthOffset(month, -1));
  const after = useAsked(monthOffset(month, 1));
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const entries = ({ calendar, recorded }: ReturnType<typeof useAsked>) =>
    entriesOf(calendar.data?.items ?? [], recorded.data ?? [], accounts, categories);
  return { ...main, ...shownEntries(month, entries(main), entries(before), entries(after)) };
}
