import type { Account } from "../../../api/types/accounts/Account";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Place } from "../../../api/types/investments/Place";
import { newId } from "../../../shared/lib/id.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

/** The option to write one that does not exist. */
export const NEW = "new";

export interface PlaceDraft {
  id: string;
  newId: string;
  name: string;
  currency: Currency;
}

export const placeDraft = (account?: string): PlaceDraft => ({ id: account ?? "", newId: newId(), name: "", currency: mainCurrency() });

/** The investment account chosen, the first one or a new one. */
export function placeOf(accounts: Account[], draft: PlaceDraft) {
  const options = accounts.filter((a) => a.kind === "investment" && !a.archived);
  const chosen = draft.id === NEW ? undefined : (options.find((a) => a.id === draft.id) ?? options[0]);
  const name = draft.name.trim();
  const place: Place = chosen ? { account_id: chosen.id } : { account_id: draft.newId, name, currency: draft.currency };
  return { options, chosen, place, error: chosen ? undefined : nameError(accounts, name), currency: chosen?.currency ?? draft.currency };
}

function nameError(accounts: Account[], name: string) {
  if (!name) return tr("Escribe el banco o la plataforma.");
  return accounts.some((a) => a.name.toLowerCase() === name.toLowerCase()) ? tr("Ya hay una cuenta con ese nombre.") : undefined;
}
