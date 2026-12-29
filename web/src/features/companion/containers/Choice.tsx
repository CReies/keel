import { notify } from "../../../shared/lib/toasts.ts";
import { choose, setOut, useCompany, useOut } from "../facades/company.ts";
import { useOwnFriends } from "../facades/friends.ts";
import { FRIENDS } from "../model/friends.ts";
import { AddCompanion } from "./AddCompanion.tsx";
import { CompanyForm } from "./CompanyForm.tsx";
import { OwnCompanion } from "./OwnCompanion.tsx";
import "./companion.css";
import { tr } from "../../../shared/language/tr.ts";

export default function Choice() {
  const { asked, name, companion } = useCompany();
  const out = useOut() === "out";
  const own = useOwnFriends();
  return (
    <section>
      <h2>{tr("Nombre y mascota")}</h2>
      {/* What arrives from another device is seen here too. */}
      <CompanyForm
        key={`${name} ${companion}`}
        company={{ asked, ...(name && { name }), ...(companion && { companion }) }}
        friends={[...FRIENDS, ...own]}
        withNobody
        more={<AddCompanion onAdded={(id) => choose(name ?? "", id)} />}
        about={(f) => f.own && <OwnCompanion key={f.id} companion={f.own} />}
        onSave={(...what) => {
          choose(...what);
          notify(tr("Guardado"));
        }}
      />
      {companion && (
        <label className="check">
          <input type="checkbox" checked={out} onChange={(e) => setOut(e.target.checked ? "out" : "away")} />
          {tr("Que ande por la pantalla en este dispositivo")}
        </label>
      )}
    </section>
  );
}
