import { useSession } from "../features/session/facades/session.ts";
import { useUsers } from "../features/session/facades/users.ts";
import { OfflineStatus } from "../features/transactions/containers/Pending.tsx";
import { Icon, NEXT, USERS } from "../shared/ui/elements/Icon.tsx";
import { pluralize } from "../shared/lib/money.ts";
import { Link } from "../shared/ui/elements/Link.tsx";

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
    </>
  );
}
