import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { CompareWith } from "../../../api/types/dashboard/CompareWith";
import { saved } from "../../../infrastructure/query/saved.ts";
import { readSummary, readTrends } from "../services/summary.ts";

export const summaryQuery = (from: string, to: string, compare: CompareWith) =>
  saved(["summary", from, to, compare], () => readSummary(from, to, compare));
export const useSummary = (from: string, to: string, compare: CompareWith) =>
  useQuery({ ...summaryQuery(from, to, compare), placeholderData: keepPreviousData });

/** The twelve months that end in the one of `month`. */
export const trendsQuery = (month: string) => saved(["trends", month], () => readTrends(month));
export const useTrends = (month: string) => useQuery({ ...trendsQuery(month), placeholderData: keepPreviousData });
