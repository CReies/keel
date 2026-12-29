import { listed } from "../../../shared/language/listed.ts";
import "./plugins.css";
import { messageOf } from "../../../shared/lib/errors.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useInstallOffers, useOffers, usePlugins } from "../facades/plugins.ts";
import { installAll } from "../model/plugins.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Before importing: that the plugins of their banks are missing, and how to have them. */
export default function BankNotice({ admin }: { admin: boolean }) {
  const { data } = usePlugins();
  if (!data || (!data.missing && data.installed.length)) return null;
  const title = data.missing ? tr("Tus bancos ahora son plugins") : tr("Instala el plugin de tu banco");
  return (
    <section className="plugin-notice" aria-labelledby="t-banks">
      <h2 id="t-banks">{title}</h2>
      <p className="muted">
        {data.missing ? tr("Lo que ya importaste sigue igual. Para leer extractos nuevos, instala los que usas.") : tr("Así Keel lee sus extractos en PDF. Los CSV entran sin instalar nada.")}
      </p>
      {admin ? <Install missing={data.missing} /> : <p>{tr("Pídeselo a quien administra este Keel.")}</p>}
    </section>
  );
}

function Install({ missing }: { missing: boolean }) {
  const offers = useOffers(missing);
  const install = useInstallOffers();
  const used = (offers.data ?? []).filter((o) => o.used);
  const names = listed(used.map((o) => o.name));
  const sites = [...new Set(used.flatMap((o) => o.new_sites))];
  if (missing && offers.isPending) return null;
  if (!used.length) {
    return (
      <Link className="button strong" href="/plugins">
        {tr("Ver los plugins")}
      </Link>
    );
  }
  return (
    <>
      <p>
        <strong>{names}</strong>
      </p>
      {sites.length > 0 && <p>{tr("Keel pedirá precios a {listed}, sin decir cuánto tienes.", { listed: listed(sites) })}</p>}
      {install.isError && (
        <p className="error" role="alert">
          {messageOf(install.error)}
        </p>
      )}
      <button
        type="button"
        className="button strong"
        disabled={install.isPending}
        onClick={() => install.mutate(used.map((o) => ({ id: o.id, sites: o.new_sites })), { onSuccess: () => notify(used.length === 1 ? `${names} instalado` : `${names} instalados`) })}
      >
        {install.isPending ? tr("Instalando…") : installAll(used.length)}
      </button>
    </>
  );
}
