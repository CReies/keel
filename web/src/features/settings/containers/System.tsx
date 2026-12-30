import { useSession } from "../../session/facades/session.ts";
import { useUsers } from "../../session/facades/users.ts";
import { OfflineStatus } from "../../transactions/containers/Pending.tsx";
import { Icon, NEXT, USERS } from "../../../shared/ui/elements/Icon.tsx";
import { isLocal } from "../../../shared/lib/edition.ts";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function System() {
  const s = useSession().data;
  const admin = s?.user?.admin ?? false;
  const users = useUsers(admin).data;
  return (
    <>
      {admin && (
        <section>
          <Link className="item" href="/usuarios">
            <Icon d={USERS} />
            <span className="item-text">
              <span className="item-name">{tr("Usuarios")}</span>
              <span className="status muted">{users ? pluralize(users.length, "persona") : tr("Quién entra a este Keel")}</span>
            </span>
            <Icon d={NEXT} size={18} />
          </Link>
        </section>
      )}
      {!isLocal && (
        <section>
          <h2>{tr("Uso sin conexión")}</h2>
          <OfflineStatus />
        </section>
      )}
      <section>
        <h2>{isLocal ? tr("Keel") : tr("Servidor")}</h2>
        <dl className="facts">
          <div>
            <dt>{tr("Dirección")}</dt>
            <dd>{location.host}</dd>
          </div>
          <div>
            <dt>{tr("Versión")}</dt>
            <dd>{s?.version}</dd>
          </div>
        </dl>
      </section>
      <section>
        <h2>{tr("Acerca de Keel")}</h2>
        <p className="muted">{tr("Es software libre, con licencia AGPL 3.0 o posterior, y gratis.")}</p>
        <div className="actions">
          <a className="button" href="https://github.com/CReies/keel" target="_blank" rel="noreferrer">
            {tr("Ver el código")}
          </a>
          <a className="button" href="/licencias.txt" target="_blank" rel="noreferrer">
            {tr("Licencias")}
          </a>
        </div>
      </section>
    </>
  );
}
