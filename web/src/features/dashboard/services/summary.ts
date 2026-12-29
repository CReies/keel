import type { CompareWith } from "../../../api/types/dashboard/CompareWith";
import type { CurrencyTrend } from "../../../api/types/dashboard/CurrencyTrend";
import type { Summary } from "../../../api/types/dashboard/Summary";
import { read } from "../../../infrastructure/http/client.ts";

export const readSummary = (from: string, to: string, compare: CompareWith) =>
  read<Summary>(`/summary?from=${from}&to=${to}&compare=${compare}`);
export const readTrends = (month: string) => read<CurrencyTrend[]>(`/trends?month=${month}`);
