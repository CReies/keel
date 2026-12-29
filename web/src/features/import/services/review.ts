import type { AccountTarget } from "../../../api/types/AccountTarget";
import type { ActualImport } from "../../../api/types/ActualImport";
import type { ChosenCategory } from "../../../api/types/ChosenCategory";
import type { CsvOptions } from "../../../api/types/CsvOptions";
import type { FoundCategory } from "../../../api/types/FoundCategory";
import type { ParsedCsv } from "../../../api/types/ParsedCsv";
import type { ParsedStatements } from "../../../api/types/ParsedStatements";
import type { PlatformReading } from "../../../api/types/PlatformReading";
import type { PlatformResult } from "../../../api/types/PlatformResult";
import type { ProductStatements } from "../../../api/types/ProductStatements";
import type { Reading } from "../../../api/types/Reading";
import type { ReadingResult } from "../../../api/types/ReadingResult";
import type { SavedCategories } from "../../../api/types/SavedCategories";
import type { StatementText } from "../../../api/types/StatementText";
import type { Undone } from "../../../api/types/Undone";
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
