import { useState } from "react";
import { notify } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { useEnter } from "../facades/devices.ts";
import { Erase } from "./InDrive.tsx";
import { reason } from "../model/words.ts";

/** Another device already shares: with its phrase, this one ends up with the same. */
export function Enter({ onDone }: { onDone: () => void }) {
  const enter = useEnter();
  const [withCode, setWithCode] = useState(false);
  const [text, setText] = useState("");
  return (
    <form
      className="form"
      onSubmit={(e) => {
        e.preventDefault();
        enter.mutate(withCode ? { code: text } : { phrase: text }, {
          onSuccess() {
            onDone();
            notify(tr("Este dispositivo ya está conectado"));
          },
        });
      }}
    >
      <p>{tr("Ya tienes datos de Keel en este Google Drive. Aquí quedarás con esos.")}</p>
      <p className="muted">{tr("Lo que hay ahora en este navegador se reemplaza. Antes se guarda una copia, que puedes descargar en esta pantalla.")}</p>
      <Field label={withCode ? tr("Código de recuperación") : tr("Frase")} error={enter.isError ? reason(enter.error) : undefined}>
        {(a) => <input {...a} type={withCode ? "text" : "password"} autoComplete="off" autoCapitalize="none" spellCheck={false} value={text} onChange={(e) => setText(e.target.value)} />}
      </Field>
      <button type="submit" className="button strong" disabled={!text.trim() || enter.isPending}>
        {enter.isPending ? tr("Abriendo…") : tr("Abrir mis datos")}
      </button>
      <button
        type="button"
        className="button quiet"
        onClick={() => {
          setWithCode(!withCode);
          setText("");
          enter.reset();
        }}
      >
        {withCode ? tr("Usar la frase") : tr("Olvidé la frase")}
      </button>
      {withCode && (
        <details>
          <summary>{tr("Tampoco tengo el código")}</summary>
          <p>{tr("Sin la frase ni el código nadie puede abrir esos datos. Puedes borrarlos y empezar de nuevo con los de este dispositivo.")}</p>
          <Erase onDone={onDone} />
        </details>
      )}
    </form>
  );
}
