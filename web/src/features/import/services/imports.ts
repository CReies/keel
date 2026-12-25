import type { ImportRecord } from "../../../api/types/ImportRecord";
import { request } from "../../../infrastructure/http/client.ts";

export const listImports = () => request<ImportRecord[]>("GET", "/imports");
