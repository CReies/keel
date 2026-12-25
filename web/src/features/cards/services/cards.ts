import type { CardSummary } from "../../../api/types/CardSummary";
import type { CardView } from "../../../api/types/CardView";
import type { Simulation } from "../../../api/types/Simulation";
import { read, request } from "../../../infrastructure/http/client.ts";

export type Purchase = { amount: number; date: string; target: string };

export const listCards = () => read<CardSummary[]>("/cards");
export const readCard = (id: string) => read<CardView>(`/cards/${id}`);
export const simulate = (id: string, p: Purchase) =>
  request<Simulation>("GET", `/cards/${id}/simulation?amount=${p.amount}&date=${p.date}${p.target && `&target=${encodeURIComponent(p.target)}`}`);
