import type { Language } from "../../../api/types/Language";
import type { LanguageChoice } from "../../../api/types/LanguageChoice";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readLanguage = () => read<LanguageChoice>("/language");
export const saveLanguage = (language: Language) => request<LanguageChoice>("PUT", "/language", { language });
