import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { CardInput } from "../../../api/types/cards/CardInput";
import type { StatementInput } from "../../../api/types/cards/StatementInput";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { deleteStatement, listCards, readCard, recordCosts, saveCard, saveStatement, simulate, type Purchase } from "../services/cards.ts";

export const cardsQuery = () => saved(["cards"], listCards);
export const useCards = () => useQuery(cardsQuery());

export const cardQuery = (id: string) => saved(["card", id], () => readCard(id));
export const useCard = (id: string | undefined) => useQuery({ ...cardQuery(id ?? ""), enabled: id !== undefined });

export const useSimulation = (id: string, p: Purchase | null) =>
  useQuery({ queryKey: ["simulation", id, p], queryFn: () => simulate(id, p!), enabled: p !== null, placeholderData: keepPreviousData });

export const useSaveCard = (id: string) => useWrite((d: CardInput) => saveCard(id, d));
export const useSaveStatement = (id: string) => useWrite(({ cutoff, ...d }: StatementInput & { cutoff: string }) => saveStatement(id, cutoff, d));
export const useDeleteStatement = (id: string, cutoff: string) => useWrite(() => deleteStatement(id, cutoff));
export const useRecordCosts = (id: string, cutoff: string) => useWrite(() => recordCosts(id, cutoff));
