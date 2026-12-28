import type { Transaction } from "../../../api/types/Transaction";
import type { Account } from "../../../api/types/Account";
import type { AccountKind } from "../../../api/types/AccountKind";
import type { Currency } from "../../../api/types/Currency";
import { currencyName, currencyTitle, sortCurrencies } from "../../../shared/lib/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";

export const ACCOUNT_KIND_NAME: Record<AccountKind, string> = {
  bank: "Cuenta de banco",
  wallet: "Billetera",
  cash: "Efectivo",
  platform: "Plataforma",
  card: "Tarjeta de crédito",
  investment: "Inversión",
  loan: "Préstamo",
};

/** Those an account can be given: a loan is only created from the loans. */
export const ACCOUNT_KINDS = (Object.entries(ACCOUNT_KIND_NAME) as [AccountKind, string][]).filter(([k]) => k !== "loan");

export type AccountSection = "accounts" | "investments" | "lent" | "cards" | "borrowed";
const SECTIONS: AccountSection[] = ["accounts", "investments", "lent", "cards", "borrowed"];

const SECTION_OF: Partial<Record<AccountKind, AccountSection>> = { card: "cards", investment: "investments" };
export const sectionOf = (c: Account): AccountSection => c.loan ?? SECTION_OF[c.kind] ?? "accounts";

const PAGE: Partial<Record<AccountKind, string>> = { card: "tarjeta", investment: "inversiones", loan: "prestamo" };
/** A card opens with its limit and cutoffs, an investment with what it holds and a loan with its payments; the rest, with their balance. */
export const accountPath = (a: { id: string; kind?: AccountKind | undefined }) => `/${(a.kind && PAGE[a.kind]) ?? "cuenta"}?id=${a.id}`;

export interface AccountGroup {
  section: AccountSection;
  currency: Currency;
  title: string;
  accounts: Account[];
  total: number;
}

const SECTION_NAME = { investments: "Inversiones", lent: "Me deben", cards: "Tarjetas", borrowed: "Debo en préstamos" };

/** The main currency first and, within each currency, what is available, invested, lent and owed. */
export function groupAccounts(accounts: Account[]): AccountGroup[] {
  return sortCurrencies(accounts.map((c) => c.currency)).flatMap((currency) =>
    SECTIONS.flatMap((section) => {
      const list = accounts.filter((c) => c.currency === currency && sectionOf(c) === section);
      if (!list.length) return [];
      const title =
        section === "accounts" ? currencyTitle(currency) : SECTION_NAME[section] + (currency === mainCurrency() ? "" : ` en ${currencyName(currency)}`);
      return [{ section, currency, title, accounts: list, total: list.reduce((a, c) => a + c.value, 0) }];
    }),
  );
}

/** Where money can come from or arrive: not a card, another investment nor a loan. */
export const cashAccounts = (accounts: Account[], currency: Currency) =>
  accounts.filter((a) => !a.archived && a.currency === currency && a.kind !== "card" && a.kind !== "investment" && a.kind !== "loan");

/** Those that can be chosen for something new: the ones of an account in use and the one it already has. */
export const currenciesIn = (accounts: Account[], chosen: Currency) =>
  sortCurrencies([chosen, ...accounts.filter((a) => !a.archived).map((a) => a.currency)]);


export const amountIn = (m: Transaction, account: Account) =>
  m.entries.reduce((a, p) => (p.account_id === account.id ? a + p.amount : a), 0);
