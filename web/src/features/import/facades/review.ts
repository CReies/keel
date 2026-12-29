import type { AccountTarget } from "../../../api/types/import/AccountTarget";
import type { CsvOptions } from "../../../api/types/import/CsvOptions";
import type { PlatformReading } from "../../../api/types/investments/PlatformReading";
import type { ProductStatements } from "../../../api/types/import/ProductStatements";
import type { Reading } from "../../../api/types/import/Reading";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { createAccount } from "../../accounts/services/accounts.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { newId } from "../../../shared/lib/id.ts";
import { openingFor } from "../model/statements.ts";
import * as api from "../services/review.ts";

export { readStatements, saveTemplate } from "../services/review.ts";
export { readFiles, readPdfs, isCashew, type LoadedFiles } from "../services/files.ts";

const preview = { staleTime: Infinity, gcTime: 0, retry: false } as const;
export const useUndoImport = (id: string) => useWrite(() => api.undoImport(id));
export const useSaveCategories = () => useWrite(api.saveCategories);
export const useStatementAccount = () => useWrite((p: ProductStatements) =>
  createAccount({ id: newId(), name: p.name, kind: p.kind, currency: p.currency, charges_gmf: false, ...openingFor(p.statements[0]!) }),
);

export function useCategoryPreview(text: string) {
  const [key] = useState(newId);
  return useQuery({ ...preview, queryKey: ["preview", key], queryFn: () => api.findCategories(text) });
}

function usePreview<T>(input: unknown, read: () => Promise<T>) {
  const [key] = useState(newId);
  return useQuery({ ...preview, queryKey: ["preview", key, input], queryFn: read, placeholderData: keepPreviousData });
}

function useImport<T>(save: () => Promise<T>) {
  const client = useQueryClient();
  return useMutation({ mutationFn: save, onSuccess: () => client.invalidateQueries({ predicate: (x) => x.queryKey[0] !== "preview" }) });
}

export const useCsvPreview = (text: string, options: CsvOptions | null) => usePreview(options, () => api.parseCsv(text, options));

export function useActual(file: File, statements: ProductStatements[], accounts: AccountTarget[]) {
  const q = usePreview(accounts, () => api.sendActual(file, statements, accounts, true));
  const importMutation = useImport(() => api.sendActual(file, statements, accounts, false));
  return { q, importMutation };
}

export function usePlatform(body: PlatformReading) {
  const q = usePreview(body, () => api.sendPlatform(body, true));
  const importMutation = useImport(() => api.sendPlatform(body, false));
  return { q, importMutation };
}

export function useReadings(body: { file: string; readings: Reading[] }, onImport?: () => Promise<unknown>) {
  const q = usePreview(body, () => api.sendReadings(body, true));
  const importMutation = useImport(async () => {
    await onImport?.();
    return api.sendReadings(body, false);
  });
  return { q, importMutation };
}
