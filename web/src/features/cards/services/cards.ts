import type { CardInput } from "../../../api/types/cards/CardInput";
import type { CardSummary } from "../../../api/types/cards/CardSummary";
import type { CardView } from "../../../api/types/cards/CardView";
import type { Simulation } from "../../../api/types/cards/Simulation";
import type { StatementInput } from "../../../api/types/cards/StatementInput";
import { read, request } from "../../../infrastructure/http/client.ts";

export type Purchase = { amount: number; date: string; target: string };

export const listCards = () => read<CardSummary[]>("/cards");
export const readCard = (id: string) => read<CardView>(`/cards/${id}`);
export const simulate = (id: string, p: Purchase) =>
  request<Simulation>("GET", `/cards/${id}/simulation?amount=${p.amount}&date=${p.date}${p.target && `&target=${encodeURIComponent(p.target)}`}`);

export const saveCard = (id: string, d: CardInput) => request<CardView>("PUT", `/cards/${id}`, d);

/** What the bank said of a cutoff. */
export const saveStatement = (id: string, cutoff: string, d: StatementInput) => request<CardView>("PUT", `/cards/${id}/statements/${cutoff}`, d);
export const deleteStatement = (id: string, cutoff: string) => request<CardView>("DELETE", `/cards/${id}/statements/${cutoff}`);
/** Its interest and fees that no transaction records yet. */
export const recordCosts = (id: string, cutoff: string) => request<CardView>("POST", `/cards/${id}/statements/${cutoff}/costs`);
