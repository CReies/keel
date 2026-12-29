import { useMutation } from "@tanstack/react-query";
import type { AssetEdit } from "../../../api/types/investments/AssetEdit";
import type { AssetPriceInput } from "../../../api/types/investments/AssetPriceInput";
import type { AssetView } from "../../../api/types/investments/AssetView";
import type { OperationInput } from "../../../api/types/investments/OperationInput";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { changeAsset, createAsset, deleteAsset, deleteOperation, deletePrice, saveOperation, savePrice, tryQuote } from "../services/assets.ts";

export const useCreateAsset = () => useWrite(createAsset);
export const useChangeAsset = (id: string) => useWrite((d: AssetEdit) => changeAsset(id, d));
export const useDeleteAsset = (a: AssetView) => useWrite(() => deleteAsset(a));
export const useSaveOperation = (asset: string) => useWrite((o: OperationInput) => saveOperation(asset, o));
export const useDeleteOperation = (asset: string) => useWrite((o: { id: string; version: number }) => deleteOperation(asset, o));
export const useSavePrice = (asset: string) => useWrite((p: AssetPriceInput) => savePrice(asset, p));
/** It saves nothing: only to see if the code is the right one. */
export const useTryQuote = () => useMutation({ mutationFn: tryQuote });
export const useDeletePrice = (asset: string, date: string) => useWrite(() => deletePrice(asset, date));
