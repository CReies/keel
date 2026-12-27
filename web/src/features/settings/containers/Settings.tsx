import type { ComponentType } from "react";
import { useSession } from "../../session/facades/session.ts";
import { BankerSettings } from "../../banker/containers/BankerSettings.tsx";
import { useLook } from "../../appearance/facades/look.ts";
import { CHAT, CONTRAST, DISKS, Icon, NEXT, SERVER, TAG, USER } from "../../../shared/ui/elements/Icon.tsx";
import { worn } from "../../appearance/model/look.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { usePath } from "../../../shared/lib/route.ts";
import { useMode } from "../../appearance/facades/preferences.ts";
import { useWide } from "../../../shared/lib/media.ts";
import { Account } from "../../session/containers/Account.tsx";
import { Appearance, MODE_NAME } from "../../appearance/containers/Appearance.tsx";
import { Categories } from "../../categories/containers/Categories.tsx";
import { Data } from "./Data.tsx";
import { System } from "./System.tsx";
import { Users } from "../../session/containers/Users.tsx";

type Section = { path: string; name: string; icon: string; View: ComponentType };

const ACCOUNT: Section = { path: "/mi-cuenta", name: "Mi cuenta", icon: USER, View: Account };
const SYSTEM: Section = { path: "/sistema", name: "Sistema", icon: SERVER, View: System };
const SECTIONS: Section[] = [
  ACCOUNT,
  { path: "/apariencia", name: "Apariencia", icon: CONTRAST, View: Appearance },
  { path: "/finanzas", name: "Finanzas", icon: TAG, View: Categories },
  { path: "/asistente", name: "Banker", icon: CHAT, View: BankerSettings },
  { path: "/datos", name: "Datos", icon: DISKS, View: Data },
  SYSTEM,
];

/** The list and its sections are one screen: with room, both are seen at once. */
export function Settings() {
  const path = usePath();
  const wide = useWide();
  const admin = useSession().data?.user?.admin ?? false;
  const users = path === "/usuarios" && admin;
  const section = users || path === "/usuarios" ? SYSTEM : (SECTIONS.find((s) => s.path === path) ?? (wide ? ACCOUNT : undefined));
  const View = users ? Users : section?.View;
  const back = users ? SYSTEM : wide ? undefined : { path: "/ajustes", name: "Ajustes" };
  return (
    <div className="settings">
      {(wide || !section) && (
        <div className="settings-menu">
          {wide ? <p className="settings-title">Ajustes</p> : <h1 className="settings-title">Ajustes</h1>}
          <Menu here={section?.path} />
        </div>
      )}
      {section && View && (
        <div key={users ? "/usuarios" : section.path} className="setting">
          <header>
            {back && (
              <Link className="back" href={back.path}>
                {back.name}
              </Link>
            )}
            <h1>{users ? "Usuarios" : section.name}</h1>
          </header>
          <View />
        </div>
      )}
    </div>
  );
}

function Menu({ here }: { here: string | undefined }) {
  const user = useSession().data?.user;
  const mode = useMode();
  const look = worn(useLook());
  const about: Record<string, string> = {
    "/mi-cuenta": user?.name ?? "",
    "/apariencia": `Tema ${look.name}, modo ${MODE_NAME[mode].toLowerCase()} y montos`,
    "/finanzas": "Categorías",
    "/asistente": "Proveedor, tope, conversaciones y Discord",
    "/datos": "Importar, exportar y copias",
    "/sistema": user?.admin ? "Usuarios, versión y uso sin conexión" : "Versión y uso sin conexión",
  };
  return (
    <nav aria-label="Ajustes">
      <ul className="item-list">
        {SECTIONS.map((s) => (
          <li key={s.path}>
            <Link className="item" href={s.path} aria-current={s.path === here ? "page" : undefined}>
              <Icon d={s.icon} />
              <span className="item-text">
                <span className="item-name">{s.name}</span>
                <span className="status muted">{about[s.path]}</span>
              </span>
              <Icon d={NEXT} size={18} />
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}
