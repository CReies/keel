import { useState, type ReactNode } from "react";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { LONGEST_NAME, type Company } from "../model/company.ts";
import type { Friend } from "../model/friends.ts";
import { Mini } from "./Mini.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = {
  company: Company;
  friends: Friend[];
  withNobody?: boolean;
  onSave: (name: string, companion: string | undefined) => void;
  /** Another way to have one, next to them. */
  more?: ReactNode;
  /** What there is to say of the one that is chosen. */
  about?: (friend: Friend) => ReactNode;
  children?: ReactNode;
};

/** Who and how it is called. Both can be left out. */
export function CompanyForm(p: Props) {
  const [name, setName] = useState(p.company.name ?? "");
  const [chosen, setCompanion] = useState(p.company.companion);
  // One of their own may be gone.
  const friend = p.friends.find((f) => f.id === chosen);
  const companion = friend?.id;
  return (
    <form
      className="form"
      onSubmit={(e) => {
        e.preventDefault();
        p.onSave(name, companion);
      }}
    >
      <fieldset className="companions">
        <legend>{tr("Mascota")}</legend>
        {p.friends.map((c) => (
          <label key={c.id}>
            <input type="radio" name="companion" checked={companion === c.id} onChange={() => setCompanion(c.id)} />
            <Mini friend={c} frame={companion === c.id ? "happy" : "sit0"} />
            {c.name}
          </label>
        ))}
        {p.more}
        {p.withNobody && (
          <label className="nobody">
            <input type="radio" name="companion" checked={!companion} onChange={() => setCompanion(undefined)} />
            {tr("Ninguna")}
          </label>
        )}
      </fieldset>
      {friend && p.about?.(friend)}
      <Field label={tr("Nombre")} help={tr("Déjalo vacío para que siga siendo «Banker».")}>
        {(a) => <input {...a} value={name} maxLength={LONGEST_NAME} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className="company-foot">
        <button type="submit" className="button strong">
          {tr("Guardar")}
        </button>
        {p.children}
      </div>
    </form>
  );
}
