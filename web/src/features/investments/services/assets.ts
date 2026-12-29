import type { AssetDetail } from "../../../api/types/investments/AssetDetail";
import type { AssetEdit } from "../../../api/types/investments/AssetEdit";
import type { AssetPrice } from "../../../api/types/investments/AssetPrice";
import type { AssetPriceInput } from "../../../api/types/investments/AssetPriceInput";
import type { AssetQuote } from "../../../api/types/investments/AssetQuote";
import type { AssetView } from "../../../api/types/investments/AssetView";
import type { Currency } from "../../../api/types/shared/Currency";
import type { NewAsset } from "../../../api/types/investments/NewAsset";
import type { OperationInput } from "../../../api/types/investments/OperationInput";
import { request } from "../../../infrastructure/http/client.ts";

export const createAsset = (d: NewAsset) => request<AssetDetail>("POST", "/assets", d);
export const changeAsset = (id: string, d: AssetEdit) => request<AssetDetail>("PUT", `/assets/${id}`, d);
export const deleteAsset = (a: AssetView) => request<null>("DELETE", `/assets/${a.id}?version=${a.version}`);
export const saveOperation = (asset: string, o: OperationInput) => request<AssetDetail>("PUT", `/assets/${asset}/operations`, o);
export const deleteOperation = (asset: string, o: { id: string; version: number }) => request<AssetDetail>("DELETE", `/assets/${asset}/operations/${o.id}?version=${o.version}`);
export const tryQuote = (q: AssetQuote & { currency: Currency }) => request<AssetPrice>("GET", `/prices/quote?${new URLSearchParams(q)}`);
export const savePrice = (asset: string, p: AssetPriceInput) => request<AssetDetail>("PUT", `/assets/${asset}/prices`, p);
export const deletePrice = (asset: string, date: string) => request<AssetDetail>("DELETE", `/assets/${asset}/prices/${date}`);
