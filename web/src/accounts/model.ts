import type { Account } from "../api/types/Account";
import type { Currency } from "../api/types/Currency";
import type { AccountKind } from "../api/types/AccountKind";
import { CURRENCY_NAME } from "../shared/lib/money.ts";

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

export const sectionOf = (c: Account): AccountSection =>
  c.loan ?? (c.kind === "card" ? "cards" : c.kind === "investment" ? "investments" : "accounts");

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

/** Pesos first and, within each currency, what is available, invested, lent and owed. */
export function groupAccounts(accounts: Account[]): AccountGroup[] {
  return (Object.keys(CURRENCY_NAME) as Currency[]).flatMap((currency) =>
    SECTIONS.flatMap((section) => {
      const list = accounts.filter((c) => c.currency === currency && sectionOf(c) === section);
      if (!list.length) return [];
      const inCurrency = CURRENCY_NAME[currency];
      const title =
        section === "accounts" ? inCurrency : SECTION_NAME[section] + (currency === "COP" ? "" : ` en ${inCurrency.toLowerCase()}`);
      return [{ section, currency, title, accounts: list, total: list.reduce((a, c) => a + c.value, 0) }];
    }),
  );
}
