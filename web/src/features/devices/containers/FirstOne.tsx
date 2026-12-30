import { useState } from "react";
import { notify } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { useBegin, useClose } from "../facades/devices.ts";
import { isLongEnough, reason, SHORTEST } from "../model/words.ts";

/** The phrase and the recovery code. Nothing is uploaded until the person says that they kept the code. */
export function FirstOne({ onDone }: { onDone: () => void }) {
  const close = useClose();
  const [phrase, setPhrase] = useState("");
  const [again, setAgain] = useState("");
  const [isTold, setIsTold] = useState(false);
  if (close.data) return <Code code={close.data} onDone={onDone} />;
  const differs = again !== "" && again !== phrase;
  return (
    <form
      className="form"
      onSubmit={(e) => {
        e.preventDefault();
        setIsTold(true);
        if (isLongEnough(phrase) && again === phrase) close.mutate(phrase);
      }}
    >
      <p>{tr("Inventa una frase larga que puedas recordar. Keel la pide una sola vez en cada dispositivo.")}</p>
      <Field label={tr("Frase")} error={isTold && !isLongEnough(phrase) ? tr("Usa al menos {count} caracteres.", { count: SHORTEST }) : undefined}>
        {(a) => <input {...a} type="password" autoComplete="new-password" value={phrase} onChange={(e) => setPhrase(e.target.value)} />}
      </Field>
      <Field label={tr("Repite la frase")} error={isTold && differs ? tr("Las dos frases no son iguales.") : undefined}>
        {(a) => <input {...a} type="password" autoComplete="new-password" value={again} onChange={(e) => setAgain(e.target.value)} />}
      </Field>
      {close.isError && <p role="alert">{reason(close.error)}</p>}
      <button type="submit" className="button strong" disabled={close.isPending || !again}>
        {close.isPending ? tr("Un momento…") : tr("Continuar")}
      </button>
    </form>
  );
}

function Code({ code, onDone }: { code: string; onDone: () => void }) {
  const begin = useBegin();
  const [isKept, setIsKept] = useState(false);
  const copy = () => navigator.clipboard.writeText(code).then(() => notify(tr("Código copiado")), () => notify(tr("No se pudo copiar. Escríbelo a mano.")));
  return (
    <div className="form">
      <p>{tr("Este código abre tus datos si olvidas la frase. Guárdalo fuera de este dispositivo: no se vuelve a mostrar.")}</p>
      <p>
        <code>{code}</code>
      </p>
      <button type="button" className="button quiet" onClick={() => void copy()}>
        {tr("Copiar el código")}
      </button>
      <p>{tr("Sin la frase, sin el código y sin un dispositivo ya conectado, nadie puede recuperar tus datos.")}</p>
      <label className="check">
        <input type="checkbox" checked={isKept} onChange={(e) => setIsKept(e.target.checked)} />
        {tr("Ya guardé el código")}
      </label>
      {begin.isError && <p role="alert">{reason(begin.error)}</p>}
      <button type="button" className="button strong" disabled={!isKept || begin.isPending} onClick={() => begin.mutate(undefined, { onSuccess: onDone })}>
        {begin.isPending ? tr("Subiendo…") : tr("Empezar a sincronizar")}
      </button>
    </div>
  );
}
