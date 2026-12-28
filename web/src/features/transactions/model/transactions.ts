import type { Category } from "../../../api/types/Category";
import type { Account } from "../../../api/types/Account";
import type { TransactionFilter } from "../../../api/types/TransactionFilter";
import type { Currency } from "../../../api/types/Currency";
import type { Transaction } from "../../../api/types/Transaction";
import type { TransactionKind } from "../../../api/types/TransactionKind";
import { mainCurrency, taxName } from "../../../shared/lib/region.ts";

export const KIND_NAME: Record<TransactionKind, string> = {
  expense: "Gasto",
  income: "Ingreso",
  transfer: "Transferencia",
  adjustment: "Ajuste",
  opening: "Saldo inicial",
};

export interface View {
  title: string;
  category: string;
  account: string;
  amount: number;
  currency: Currency;
  /** Transfers neither add nor subtract: they go unsigned. */
  signed: boolean;
}

export function describe(m: Transaction, accounts: Account[], categories: Category[]): View {
  const account = (id: string | undefined) => accounts.find((c) => c.id === id);
  const mainEntries = m.entries.filter((p) => p.role === "main");
  const first = mainEntries[0];
  const categoryName = categories.find((c) => c.id === first?.category_id)?.name;
  const source = account(first?.account_id);
  if (m.kind === "transfer") {
    const target = account(mainEntries[1]?.account_id);
    const route = `${source?.name ?? "?"} a ${target?.name ?? "?"}`;
    return {
      title: m.description || "Transferencia",
      category: m.entries.some((p) => p.role === "gmf") ? `Transferencia con ${taxName()}` : "Transferencia",
      account: route,
      amount: Math.abs(first?.amount ?? 0),
      currency: source?.currency ?? mainCurrency(),
      signed: false,
    };
  }
  const total = m.entries.reduce((a, p) => a + p.amount, 0);
  const ownName =
    m.kind !== "expense" && m.kind !== "income"
      ? KIND_NAME[m.kind]
      : mainEntries.length > 1
        ? `Dividido en ${mainEntries.length}`
        : (categoryName ?? "Sin categoría");
  const category = m.kind === "expense" && total > 0 ? `${ownName} (devolución)` : ownName;
  return {
    title: m.description || category,
    category,
    account: source?.name ?? "",
    amount: total,
    currency: source?.currency ?? mainCurrency(),
    signed: true,
  };
}

const FILTER_KEYS = ["text", "account_id", "category_id", "direct", "kind", "from", "to", "tag"] as const;
export type FilterKey = (typeof FILTER_KEYS)[number];

/** Empty takes it away. */
export type FilterChange = Partial<Record<FilterKey, string>>;

export function readFilter(search: string): TransactionFilter {
  const q = new URLSearchParams(search);
  const texts = Object.fromEntries(FILTER_KEYS.flatMap((k) => (k !== "direct" && q.get(k) ? [[k, q.get(k)]] : [])));
  return { ...texts, ...(q.get("direct") === "true" && { direct: true }) };
}

/** What the filter shows, for a spreadsheet. */
export const exportPath = (filter: TransactionFilter) => {
  const q = new URLSearchParams(Object.entries(filter).map(([k, v]) => [k, String(v)]));
  return `/api/transactions/export${q.size ? `?${q}` : ""}`;
};

export function transactionsPath(filter: FilterChange): string {
  const q = new URLSearchParams(Object.entries(filter).filter(([, v]) => v));
  return `/movimientos${q.size ? `?${q}` : ""}`;
}
