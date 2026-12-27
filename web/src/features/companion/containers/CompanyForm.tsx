import { useState, type ReactNode } from "react";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { LONGEST_NAME, type Company } from "../model/company.ts";
import { COMPANIONS, type CompanionId } from "../model/companions.ts";
import { Mini } from "./Mini.tsx";

type Props = {
  company: Company;
  withNobody?: boolean;
  onSave: (name: string, companion: CompanionId | undefined) => void;
  children?: ReactNode;
};

/** Who and how it is called. Both can be left out. */
export function CompanyForm(p: Props) {
  const [name, setName] = useState(p.company.name ?? "");
  const [companion, setCompanion] = useState(p.company.companion);
  return (
    <form
      className="form"
      onSubmit={(e) => {
        e.preventDefault();
        p.onSave(name, companion);
      }}
    >
      <fieldset className="companions">
        <legend>Mascota</legend>
        {COMPANIONS.map((c) => (
          <label key={c.id}>
            <input type="radio" name="companion" checked={companion === c.id} onChange={() => setCompanion(c.id)} />
            <Mini id={c.id} frame={companion === c.id ? "happy" : "sit0"} />
            {c.name}
          </label>
        ))}
        {p.withNobody && (
          <label className="nobody">
            <input type="radio" name="companion" checked={!companion} onChange={() => setCompanion(undefined)} />
            Ninguna
          </label>
        )}
      </fieldset>
      <Field label="Nombre" help="Déjalo vacío para que siga siendo «Banker».">
        {(a) => <input {...a} value={name} maxLength={LONGEST_NAME} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className="company-foot">
        <button type="submit" className="button strong">
          Guardar
        </button>
        {p.children}
      </div>
    </form>
  );
}
