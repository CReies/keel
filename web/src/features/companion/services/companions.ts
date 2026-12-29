import type { Companion } from "../../../api/types/Companion";
import type { CompanionPreview } from "../../../api/types/CompanionPreview";
import { request } from "../../../infrastructure/http/client.ts";

export const listCompanions = () => request<Companion[]>("GET", "/companions");
export const previewCompanion = (file: File) => request<CompanionPreview>("POST", "/companions/preview", file);
export const addCompanion = (file: File) => request<Companion>("POST", "/companions", file);
export const removeCompanion = (id: string) => request("DELETE", `/companions/${encodeURIComponent(id)}`);
