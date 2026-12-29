import type { AssetDetail } from "../../../api/types/investments/AssetDetail";
import type { ExchangeRate } from "../../../api/types/investments/ExchangeRate";
import type { ExchangeRateInput } from "../../../api/types/investments/ExchangeRateInput";
import type { Fund } from "../../../api/types/investments/Fund";
import type { Portfolio } from "../../../api/types/investments/Portfolio";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readPortfolio = () => read<Portfolio>("/investments");
export const readAsset = (id: string) => read<AssetDetail>(`/assets/${id}`);
export const readRates = (date: string) => read<ExchangeRate[]>(`/rates${date && `?date=${date}`}`);
export const findFunds = (text: string) => request<Fund[]>("GET", `/funds?text=${encodeURIComponent(text)}`);

/** `false` if a source did not answer. */
export const refreshPrices = () => request<boolean>("POST", "/prices/refresh");
export const saveRate = (r: ExchangeRateInput) => request<ExchangeRate[]>("PUT", "/rates", r);
