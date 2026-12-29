import type { Language } from "../../../api/types/language/Language";
import { language } from "../../../shared/language/current.ts";
import { LANGUAGES } from "../../../shared/language/languages.ts";
import { tr } from "../../../shared/language/tr.ts";
import { notifyError } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { useSaveLanguage } from "../facades/language.ts";

type Props = { label: string; help?: string; disabled?: boolean; onChoose: (l: Language) => void };

/** Each one with its own name: whoever cannot read this page still finds theirs. */
export const LanguageSelect = ({ label, help, disabled, onChoose }: Props) => (
  <Field label={label} {...(help && { help })}>
    {(a) => (
      <select {...a} value={language} disabled={disabled} onChange={(e) => onChoose(e.target.value as Language)}>
        {Object.entries(LANGUAGES).map(([code, name]) => (
          <option key={code} value={code} lang={code}>
            {name}
          </option>
        ))}
      </select>
    )}
  </Field>
);

/** For everything of this person: also the app, the Banker and the bots. */
export function LanguageSettings() {
  const save = useSaveLanguage();
  return (
    <section>
      <h2>{tr("Idioma")}</h2>
      <LanguageSelect
        label={tr("Idioma de Keel")}
        help={tr("También el de la app, el Banker y los bots. Lo que escribiste no cambia.")}
        disabled={save.isPending}
        onChoose={(l) => save.mutate(l, { onError: notifyError })}
      />
    </section>
  );
}
