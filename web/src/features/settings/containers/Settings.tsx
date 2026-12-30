import type { ComponentType } from "react";
import { useSession } from "../../session/facades/session.ts";
import { useLook } from "../../appearance/facades/look.ts";
import { CHAT, CONTRAST, DISKS, HEART, Icon, NEXT, PLUG, SERVER, TAG, USER } from "../../../shared/ui/elements/Icon.tsx";
import { worn } from "../../appearance/model/look.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { usePath } from "../../../shared/lib/route.ts";
import { useMode } from "../../appearance/facades/preferences.ts";
import { isLocal } from "../../../shared/lib/edition.ts";
import { useWide } from "../../../shared/lib/device/media.ts";
import { Account } from "../../session/containers/Account.tsx";
import { LanguageSettings } from "../../language/containers/LanguageSettings.tsx";
import { Appearance, MODE_NAME } from "../../appearance/containers/Appearance.tsx";
import { Categories } from "../../categories/containers/Categories.tsx";
import { PluginSettings } from "../../plugins/containers/PluginSettings.tsx";
import { RegionLink } from "../../region/containers/RegionLink.tsx";
import { Data } from "./Data.tsx";
import { System } from "./System.tsx";
import { BankerSettings, RegionSettings, Users } from "./rare.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Section = { path: string; name: string; icon: string; View: ComponentType; admin?: true };

const ACCOUNT: Section = { path: "/mi-cuenta", name: tr("Mi cuenta"), icon: USER, View: Mine };
const SYSTEM: Section = { path: "/sistema", name: tr("Sistema"), icon: SERVER, View: System };
const FINANCES: Section = { path: "/finanzas", name: tr("Finanzas"), icon: TAG, View: Finances };
const SECTIONS: Section[] = [
  ACCOUNT,
  { path: "/apariencia", name: tr("Apariencia"), icon: CONTRAST, View: Appearance },
  FINANCES,
  { path: "/asistente", name: tr("Banker"), icon: CHAT, View: BankerSettings },
  { path: "/datos", name: tr("Datos"), icon: DISKS, View: Data },
  { path: "/plugins", name: tr("Plugins"), icon: PLUG, View: PluginSettings, admin: true },
  SYSTEM,
];

const sectionsFor = (admin: boolean) => SECTIONS.filter((s) => (admin || !s.admin) && !(isLocal && s.View === BankerSettings));

/** Screens inside a section. */
const INNER: Record<string, { name: string; of: Section; View: ComponentType; admin?: true }> = {
  "/usuarios": { name: tr("Usuarios"), of: SYSTEM, View: Users, admin: true },
  "/pais": { name: tr("País y moneda"), of: FINANCES, View: RegionSettings },
};

function Mine() {
  return (
    <>
      <LanguageSettings />
      {!isLocal && <Account />}
    </>
  );
}

function Finances() {
  return (
    <>
      <RegionLink />
      <Categories />
    </>
  );
}

/** The list and its sections are one screen: with room, both are seen at once. */
export function Settings() {
  const path = usePath();
  const wide = useWide();
  const admin = useSession().data?.user?.admin ?? false;
  const asked = INNER[path];
  const inner = asked && (admin || !asked.admin) ? asked : undefined;
  const section = asked?.of ?? sectionsFor(admin).find((s) => s.path === path) ?? (wide ? ACCOUNT : undefined);
  const View = inner?.View ?? section?.View;
  const back = inner?.of ?? (wide ? undefined : { path: "/ajustes", name: tr("Ajustes") });
  return (
    <div className="settings">
      {(wide || !section) && (
        <div className="settings-menu">
          {wide ? <p className="settings-title">{tr("Ajustes")}</p> : <h1 className="settings-title">{tr("Ajustes")}</h1>}
          <Menu here={section?.path} />
        </div>
      )}
      {section && View && (
        <div key={inner ? path : section.path} className="setting">
          <header>
            {back && (
              <Link className="back" href={back.path}>
                {back.name}
              </Link>
            )}
            <h1>{inner?.name ?? section.name}</h1>
          </header>
          <View />
        </div>
      )}
    </div>
  );
}

function aboutSystem(admin: boolean) {
  if (isLocal) return tr("Versión y licencias");
  return admin ? tr("Usuarios, versión y uso sin conexión") : tr("Versión y uso sin conexión");
}

function Menu({ here }: { here: string | undefined }) {
  const user = useSession().data?.user;
  const mode = useMode();
  const look = worn(useLook());
  const about: Record<string, string> = {
    "/mi-cuenta": user?.name ?? "",
    "/apariencia": tr("Tema {name}, modo {name2} y montos", { name: look.name, name2: MODE_NAME[mode].toLowerCase() }),
    "/finanzas": tr("País, moneda y categorías"),
    "/asistente": tr("Proveedor, tope, conversaciones, Discord y Telegram"),
    "/datos": isLocal ? tr("Exportar y copias") : tr("Importar, exportar y copias"),
    "/plugins": tr("Extractos y precios que Keel sabe leer"),
    "/sistema": aboutSystem(user?.admin ?? false),
  };
  return (
    <nav aria-label={tr("Ajustes")}>
      <ul className="item-list">
        {sectionsFor(user?.admin ?? false).map((s) => (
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
      <a className="button support" href="https://github.com/sponsors/CReies" target="_blank" rel="noreferrer">
        <Icon d={HEART} size={20} />
        {tr("Apoyar Keel")}
      </a>
    </nav>
  );
}
