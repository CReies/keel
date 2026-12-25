import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { listCards, readCard, simulate, type Purchase } from "../services/cards.ts";

export const cardsQuery = () => saved(["cards"], listCards);
export const useCards = () => useQuery(cardsQuery());

export const cardQuery = (id: string) => saved(["card", id], () => readCard(id));
export const useCard = (id: string | undefined) => useQuery({ ...cardQuery(id ?? ""), enabled: id !== undefined });

export const useSimulation = (id: string, p: Purchase | null) =>
  useQuery({ queryKey: ["simulation", id, p], queryFn: () => simulate(id, p!), enabled: p !== null, placeholderData: keepPreviousData });
