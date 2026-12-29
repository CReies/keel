import { listed } from "../../../shared/language/listed.ts";
import type { Category } from "../../../api/types/categories/Category";
import { shortDate } from "../../../shared/lib/dates.ts";
import type { Account } from "../../../api/types/accounts/Account";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { TransactionKind } from "../../../api/types/transactions/TransactionKind";
import type { CardUse } from "./card.ts";
import { tr } from "../../../shared/language/tr.ts";

export function splitProblem(amounts: (number | null)[], remaining: number) {
  if (amounts.some((m) => !m)) return tr("Escribe el monto de cada parte.");
  if (remaining) return tr("Las partes deben sumar el monto total.");
}

// Income on a card is money it gives back; adjustments keep what they already were.
export function cardPurpose(kind: TransactionKind, account: Account | undefined, target: Account | undefined, refund: boolean, tx?: Transaction): CardUse {
  if (kind === "transfer" && target?.kind === "card") return "payment";
  if (account?.kind !== "card") return null;
  if (kind === "transfer") return "withdrawal";
  if (kind === "income") return tx?.card?.nature === "payment" ? "payment" : "refund";
  if (kind === "expense") return refund ? "refund" : "expense";
  return null;
}

export function accountChoices(
  allAccounts: Account[], kind: TransactionKind, mainEntries: Transaction["entries"],
  chosenAccount?: string, chosenTarget?: string, suggested?: string | null,
) {
  const accounts = allAccounts.filter((c) => (!c.archived && (kind === "transfer" || c.kind !== "loan")) || mainEntries.some((p) => p.account_id === c.id));
  const account =
    accounts.find((c) => c.id === (chosenAccount ?? suggested) && (chosenAccount || c.id !== chosenTarget)) ??
    accounts.find((c) => c.id !== chosenTarget) ??
    accounts[0];
  const others = accounts.filter((c) => c.id !== account?.id);
  const target = others.find((c) => c.id === chosenTarget) ?? others[0];
  return { accounts, account, others, target };
}

export function categoryChoices(categories: Category[], kind: TransactionKind, category: string, frequent: string[] = []) {
  const ofKind = categories.filter((c) => c.kind === kind && !c.archived && !c.system);
  const used = frequent.filter((id) => ofKind.some((c) => c.id === id));
  const parents = new Set(ofKind.map((c) => c.parent_id));
  const quick = [...new Set([...used, ...ofKind.filter((c) => !parents.has(c.id)).map((c) => c.id)])].slice(0, 6);
  if (category && !quick.includes(category) && ofKind.some((c) => c.id === category)) quick[5] = category;
  return { ofKind, quick };
}

export function noticeFor(date: string, account?: Account, target?: Account) {
  const closedAccounts = [account, target].filter((c) => c?.closed_until && date <= c.closed_until);
  return closedAccounts.length
    ? tr("{names}: cuadrada hasta el {date}. Guardar aquí puede cambiar ese saldo.", { names: listed(closedAccounts.map((c) => c!.name)), date: shortDate(closedAccounts[0]!.closed_until!) })
    : undefined;
}
