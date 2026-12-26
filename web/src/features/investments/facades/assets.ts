import type { AssetEdit } from "../../../api/types/AssetEdit";
import type { AssetPriceInput } from "../../../api/types/AssetPriceInput";
import type { AssetView } from "../../../api/types/AssetView";
import type { OperationInput } from "../../../api/types/OperationInput";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { changeAsset, createAsset, deleteAsset, deleteOperation, deletePrice, saveOperation, savePrice } from "../services/assets.ts";

export const useCreateAsset = () => useWrite(createAsset);
export const useChangeAsset = (id: string) => useWrite((d: AssetEdit) => changeAsset(id, d));
export const useDeleteAsset = (a: AssetView) => useWrite(() => deleteAsset(a));
export const useSaveOperation = (asset: string) => useWrite((o: OperationInput) => saveOperation(asset, o));
export const useDeleteOperation = (asset: string) => useWrite((o: { id: string; version: number }) => deleteOperation(asset, o));
export const useSavePrice = (asset: string) => useWrite((p: AssetPriceInput) => savePrice(asset, p));
export const useDeletePrice = (asset: string, date: string) => useWrite(() => deletePrice(asset, date));
