import { Field } from "../../../shared/ui/blocks/Field.tsx";

export type Terms = { annual: string; due: string };

export const TermFields = ({ terms, onChange, error }: { terms: Terms; onChange: (t: Terms) => void; error: string | undefined }) => (
  <div className="pair">
    <Field label="Tasa E.A. % (opcional)" error={error}>
      {(a) => <input {...a} value={terms.annual} inputMode="decimal" autoComplete="off" onChange={(e) => onChange({ ...terms, annual: e.target.value })} />}
    </Field>
    <Field label="Se termina de pagar (opcional)">
      {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={terms.due} onChange={(e) => onChange({ ...terms, due: e.target.value })} />}
    </Field>
  </div>
);
