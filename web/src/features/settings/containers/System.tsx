import { useSession } from "../../session/facades/session.ts";
import { useUsers } from "../../session/facades/users.ts";
import { OfflineStatus } from "../../transactions/containers/Pending.tsx";
import { Icon, NEXT, USERS } from "../../../shared/ui/elements/Icon.tsx";
import { pluralize } from "../../../shared/lib/money.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";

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
              <span className="item-name">Usuarios</span>
              <span className="status muted">{users ? pluralize(users.length, "persona") : "Quién entra a este Keel"}</span>
            </span>
            <Icon d={NEXT} size={18} />
          </Link>
        </section>
      )}
      <section>
        <h2>Uso sin conexión</h2>
        <OfflineStatus />
      </section>
      <section>
        <h2>Servidor</h2>
        <dl className="facts">
          <div>
            <dt>Dirección</dt>
            <dd>{location.host}</dd>
          </div>
          <div>
            <dt>Versión</dt>
            <dd>{s?.version}</dd>
          </div>
        </dl>
      </section>
      <section>
        <h2>Acerca de Keel</h2>
        <p className="muted">Es software libre, con licencia AGPL 3.0 o posterior, y gratis. Si te sirve, puedes apoyar su desarrollo.</p>
        <div className="actions">
          <a className="button" href="https://github.com/CReies/keel" target="_blank" rel="noreferrer">
            Ver el código
          </a>
          <a className="button" href="/licencias.txt" target="_blank" rel="noreferrer">
            Licencias
          </a>
          <a className="button" href="https://github.com/sponsors/CReies" target="_blank" rel="noreferrer">
            Apoyar
          </a>
        </div>
      </section>
    </>
  );
}
