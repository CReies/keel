import type { Category } from "../../../api/types/categories/Category";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { TransactionFilter } from "../../../api/types/transactions/TransactionFilter";

const plain = (s: string) => s.normalize("NFD").replace(/[\u0300-\u0302\u0308]/g, "").toLowerCase();

/** The filters of the list, over what is kept here. */
export function filterRecent(list: Transaction[], f: TransactionFilter, categories: Category[]): Transaction[] {
  const text = f.text && plain(f.text.trim());
  const ofCategory = (id: string | null) => id !== null && (id === f.category_id || (!f.direct && categories.some((c) => c.id === id && c.parent_id === f.category_id)));
  return list.filter(
    (m) =>
      (!text || plain(`${m.description} ${m.note}`).includes(text)) &&
      (!f.kind || m.kind === f.kind) &&
      (!f.from || m.date >= f.from) &&
      (!f.to || m.date <= f.to) &&
      (!f.tag || m.tags.includes(f.tag)) &&
      (!f.account_id || m.entries.some((e) => e.account_id === f.account_id && (f.verified === undefined || e.verified === f.verified))) &&
      (!f.category_id ||
        (f.category_id === "none"
          ? (m.kind === "expense" || m.kind === "income") && m.entries.some((e) => e.role === "main" && e.category_id === null)
          : m.entries.some((e) => ofCategory(e.category_id)))),
  );
}
