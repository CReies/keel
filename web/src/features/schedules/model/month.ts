import type { Account } from "../../../api/types/accounts/Account";
import type { CalendarItem } from "../../../api/types/schedules/CalendarItem";
import type { Category } from "../../../api/types/categories/Category";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { dayAndMonth } from "../../../shared/lib/dates.ts";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { describe } from "../../transactions/model/transactions.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What already happened, what asks for an answer and what is coming. */
export type EntryState = "recorded" | "due" | "upcoming";

/** Something on a day of the month. */
export type Entry = {
  key: string;
  date: string;
  name: string;
  amount: number;
  currency: Currency;
  signed: boolean;
} & ({ state: "recorded"; transaction: Transaction; about: string } | { state: "due" | "upcoming"; item: CalendarItem });

const ORDER: Record<EntryState, number> = { due: 0, upcoming: 1, recorded: 2 };

/**
 * What is scheduled and what is recorded, together. What a schedule already recorded is among the transactions,
 * with the date it really had: its item of the calendar is left out so it is not seen twice.
 */
export function entriesOf(items: CalendarItem[], transactions: Transaction[], accounts: Account[], categories: Category[]): Entry[] {
  const coming: Entry[] = items.flatMap((item) =>
    item.status === "recorded"
      ? []
      : [{ key: `${item.source} ${item.id} ${item.date}`, date: item.date, name: item.name, amount: item.amount, currency: item.currency, signed: item.flow === "receive", state: item.status, item }],
  );
  const done: Entry[] = transactions
    .filter((t) => t.kind === "expense" || t.kind === "income" || t.kind === "transfer")
    .map((transaction) => {
      const v = describe(transaction, accounts, categories);
      const about = v.title === v.category ? v.account : `${v.category}, ${v.account}`;
      return { key: transaction.id, date: transaction.date, name: v.title, amount: v.amount, currency: v.currency, signed: v.signed, state: "recorded", transaction, about };
    });
  return [...coming, ...done].sort((a, b) => a.date.localeCompare(b.date) || ORDER[a.state] - ORDER[b.state]);
}

/** How many fit in a day of the grid. */
export const IN_CELL = 3;

/** `5 de enero: 2 registrados, 1 programado`. */
export function dayLabel(date: string, list: Entry[]): string {
  const count = (state: EntryState) => list.filter((e) => e.state === state).length;
  const parts = [
    count("due") > 0 && tr("{count} por confirmar", { count: count("due") }),
    count("upcoming") > 0 && pluralize(count("upcoming"), "programado"),
    count("recorded") > 0 && pluralize(count("recorded"), "registrado"),
  ].filter(Boolean);
  return parts.length ? `${dayAndMonth(date)}: ${parts.join(", ")}` : dayAndMonth(date);
}

const ADDRESS = /^\d{4}-(0[1-9]|1[0-2])(-(0[1-9]|[12]\d|3[01]))?$/;

/** The month and the day that the address asks for. */
export function readShown(search: string, today: string): { month: string; day: string | undefined } {
  const q = new URLSearchParams(search);
  const [day, month] = [q.get("dia"), q.get("mes")].map((v) => (v && ADDRESS.test(v) ? v : undefined));
  const date = day ?? month ?? today;
  return { month: `${date.slice(0, 7)}-01`, day: day?.length === 10 ? day : undefined };
}
