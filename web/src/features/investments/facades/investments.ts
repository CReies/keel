import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { findFunds, readAsset, readPortfolio } from "../services/investments.ts";

export const investmentsQuery = () => saved(["investments"], readPortfolio);
export const useInvestments = () => useQuery(investmentsQuery());
export const useAsset = (id: string) => useQuery(saved(["asset", id], () => readAsset(id)));

export const useFunds = (text: string) =>
  useQuery({ queryKey: ["funds", text], queryFn: () => findFunds(text), enabled: text.length > 2, placeholderData: keepPreviousData, staleTime: Infinity });
