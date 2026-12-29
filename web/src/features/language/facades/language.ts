import { useQuery } from "@tanstack/react-query";
import type { LanguageChoice } from "../../../api/types/language/LanguageChoice";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { language, speak } from "../../../shared/language/current.ts";
import { readLanguage, saveLanguage } from "../services/language.ts";

/** What Keel answers is what counts, also over what this browser remembered. */
function settle(v: LanguageChoice) {
  if (v.language) speak(v.language);
  return v;
}

/** The first device of someone says which one they read: the bots and the Banker need to know it too. */
const agree = async () => {
  const v = await readLanguage();
  return v.language ? settle(v) : saveLanguage(language);
};

/** Follows the language of who is in. It is asked for once, and never waited for. */
export const useLanguageSync = () => void useQuery({ queryKey: ["language"], queryFn: agree, staleTime: Infinity, retry: false });

export const useSaveLanguage = () => useWrite((l: typeof language) => saveLanguage(l).then(settle));
