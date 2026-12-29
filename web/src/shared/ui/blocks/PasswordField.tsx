import { useState } from "react";
import { Field } from "./Field.tsx";
import { tr } from "../../language/tr.ts";

export const MIN_PASSWORD = 10;

/** With `fresh` it is a new one: the browser offers to create it and to save it. */
export function PasswordField(p: { label: string; value: string; onChange: (v: string) => void; fresh?: boolean; error?: string | undefined; help?: string }) {
  const [visible, setVisible] = useState(false);
  return (
    <Field label={p.label} error={p.error} help={p.help}>
      {(a) => (
        <span className="with-button">
          <input
            {...a}
            required
            type={visible ? "text" : "password"}
            autoComplete={p.fresh ? "new-password" : "current-password"}
            autoCapitalize="none"
            spellCheck={false}
            value={p.value}
            onChange={(e) => p.onChange(e.target.value)}
          />
          <button type="button" className="button quiet" aria-pressed={visible} aria-label={tr("Mostrar: {label}", { label: p.label })} onClick={() => setVisible(!visible)}>
            {visible ? tr("Ocultar") : tr("Mostrar")}
          </button>
        </span>
      )}
    </Field>
  );
}
