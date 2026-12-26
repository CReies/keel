import type { CompareWith } from "../../../api/types/CompareWith";
import type { CurrencyTrend } from "../../../api/types/CurrencyTrend";
import type { Summary } from "../../../api/types/Summary";
import { read } from "../../../infrastructure/http/client.ts";

export const readSummary = (from: string, to: string, compare: CompareWith) =>
  read<Summary>(`/summary?from=${from}&to=${to}&compare=${compare}`);
export const readTrends = (month: string) => read<CurrencyTrend[]>(`/trends?month=${month}`);
