import type { Language } from "../../../api/types/language/Language";
import type { LanguageChoice } from "../../../api/types/language/LanguageChoice";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readLanguage = () => read<LanguageChoice>("/language");
export const saveLanguage = (language: Language) => request<LanguageChoice>("PUT", "/language", { language });
