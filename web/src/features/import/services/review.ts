import type { AccountTarget } from "../../../api/types/import/AccountTarget";
import type { ActualImport } from "../../../api/types/import/ActualImport";
import type { ChosenCategory } from "../../../api/types/import/ChosenCategory";
import type { CsvOptions } from "../../../api/types/import/CsvOptions";
import type { FoundCategory } from "../../../api/types/import/FoundCategory";
import type { ParsedCsv } from "../../../api/types/import/ParsedCsv";
import type { ParsedStatements } from "../../../api/types/import/ParsedStatements";
import type { PlatformReading } from "../../../api/types/investments/PlatformReading";
import type { PlatformResult } from "../../../api/types/investments/PlatformResult";
import type { ProductStatements } from "../../../api/types/import/ProductStatements";
import type { Reading } from "../../../api/types/import/Reading";
import type { ReadingResult } from "../../../api/types/import/ReadingResult";
import type { SavedCategories } from "../../../api/types/import/SavedCategories";
import type { StatementText } from "../../../api/types/import/StatementText";
import type { Undone } from "../../../api/types/import/Undone";
import { request } from "../../../infrastructure/http/client.ts";

export const readStatements = (texts: StatementText[]) => request<ParsedStatements>("POST", "/imports/statements", texts);
export const undoImport = (id: string) => request<Undone>("POST", `/imports/${id}/undo`);
export const findCategories = (text: string) => request<FoundCategory[]>("POST", "/imports/categories/preview", { text });
export const saveCategories = (chosen: ChosenCategory[]) => request<SavedCategories>("POST", "/imports/categories", chosen);
export const parseCsv = (text: string, options: CsvOptions | null) => request<ParsedCsv>("POST", "/imports/csv", { text, options });
export const saveTemplate = (name: string, headers: string[], options: CsvOptions) =>
  request("PUT", `/csv-templates/${encodeURIComponent(name.trim())}`, { headers, options });

export function sendActual(file: File, statements: ProductStatements[], accounts: AccountTarget[], preview: boolean) {
  const f = new FormData();
  f.set("file", file);
  f.set("options", JSON.stringify({ statements: statements.flatMap((p) => p.statements), accounts }));
  return request<ActualImport>("POST", preview ? "/imports/actual/preview" : "/imports/actual", f);
}

export const sendPlatform = (body: PlatformReading, preview: boolean) =>
  request<PlatformResult>("POST", preview ? "/imports/investments/preview" : "/imports/investments", body);

export const sendReadings = (body: { file: string; readings: Reading[] }, preview: boolean) =>
  request<ReadingResult[]>("POST", preview ? "/imports/reading/preview" : "/imports/reading", body);
