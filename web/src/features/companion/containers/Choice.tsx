import { notify } from "../../../shared/lib/toasts.ts";
import { choose, setOut, useCompany, useOut } from "../facades/company.ts";
import { CompanyForm } from "./CompanyForm.tsx";
import "./companion.css";

export default function Choice() {
  const { asked, name, companion } = useCompany();
  const out = useOut() === "out";
  return (
    <section>
      <h2>Nombre y mascota</h2>
      {/* What arrives from another device is seen here too. */}
      <CompanyForm
        key={`${name} ${companion}`}
        company={{ asked, ...(name && { name }), ...(companion && { companion }) }}
        withNobody
        onSave={(...what) => {
          choose(...what);
          notify("Guardado");
        }}
      />
      {companion && (
        <label className="check">
          <input type="checkbox" checked={out} onChange={(e) => setOut(e.target.checked ? "out" : "away")} />
          Que ande por la pantalla en este dispositivo
        </label>
      )}
    </section>
  );
}
