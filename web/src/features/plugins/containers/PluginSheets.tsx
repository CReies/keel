import { listed } from "../../../shared/language/listed.ts";
import { useState } from "react";
import type { OfferedPlugin } from "../../../api/types/plugins/OfferedPlugin";
import type { Plugin } from "../../../api/types/plugins/Plugin";
import type { PluginPreview } from "../../../api/types/plugins/PluginPreview";
import { messageOf } from "../../../shared/lib/errors.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { useInstallFile, useInstallOffer, useRemovePlugin } from "../facades/plugins.ts";
import { doneBy, missesKey, readBy } from "../model/plugins.ts";
import { About } from "../ui/About.tsx";
import { PluginKey } from "./PluginKey.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export type ChosenFile = { file: File; preview: PluginPreview };

export function InstallOffer({ offer, onDone }: { offer: OfferedPlugin; onDone: () => void }) {
  const install = useInstallOffer();
  return (
    <div className="form">
      <About version={offer.version} author={offer.author} official statements={offer.statements} sites={offer.sites} />
      <NewSites list={offer.installed ? offer.new_sites : []} />
      <InstallFoot label={offer.installed ? tr("Actualizar") : tr("Instalar")} busy={install.isPending} error={install.error} onCancel={onDone} onInstall={() => install.mutate({ id: offer.id, sites: offer.new_sites }, { onSuccess: (p) => finish(p, onDone) })} />
    </div>
  );
}

export function InstallFile({ chosen: { file, preview }, onDone }: { chosen: ChosenFile; onDone: () => void }) {
  const install = useInstallFile();
  const { plugin, replaces, new_sites } = preview;
  return (
    <div className="form">
      <About version={plugin.version} author={plugin.author} official={false} statements={readBy(plugin).length > 0} sites={plugin.prices?.sites ?? []} />
      <p>
        {doneBy(plugin)}
        {replaces && ` ${tr("Reemplaza la versión {replaces} que ya tienes.", { replaces })}`}
      </p>
      <NewSites list={replaces ? new_sites : []} />
      <InstallFoot label={replaces ? tr("Reemplazar") : tr("Instalar")} busy={install.isPending} error={install.error} onCancel={onDone} onInstall={() => install.mutate({ file, sites: new_sites }, { onSuccess: (p) => finish(p, onDone) })} />
    </div>
  );
}

/** What changes for whoever already had it. */
const NewSites = ({ list }: { list: string[] }) =>
  list.length > 0 && (
    <p>
      {rich("{strong} Antes no lo hacía. Si el plugin usa una clave, habrá que escribirla otra vez.", { strong: <strong>{tr("Esta versión también pregunta a {listed}.", { listed: listed(list) })}</strong> })}
    </p>
  );

function finish(plugin: Plugin, onDone: () => void) {
  onDone();
  notify(missesKey(plugin) ? tr("{name} instalado. Ábrelo para escribir su clave", { name: plugin.name }) : tr("{name} instalado", { name: plugin.name }));
}

type Foot = { label: string; busy: boolean; error: unknown; onInstall: () => void; onCancel: () => void };

function InstallFoot({ label, busy, error, onInstall, onCancel }: Foot) {
  return (
    <footer className="sheet-foot">
      {Boolean(error) && (
        <p className="error" role="alert">
          {messageOf(error)}
        </p>
      )}
      <button type="button" className="button strong" disabled={busy} onClick={onInstall}>
        {busy ? tr("Instalando…") : label}
      </button>
      <button type="button" className="button quiet" onClick={onCancel}>
        {tr("Cancelar")}
      </button>
    </footer>
  );
}

export function InstalledPlugin({ plugin, onDone }: { plugin: Plugin; onDone: () => void }) {
  const [sure, setSure] = useState(false);
  const remove = useRemovePlugin();
  const reads = readBy(plugin).length > 0;
  function confirm() {
    remove.mutate(plugin.id, {
      onSuccess() {
        onDone();
        notify(tr("{name} se quitó", { name: plugin.name }));
      },
      onError: notifyError,
    });
  }
  return (
    <div className="form">
      <About version={plugin.version} author={plugin.author} official={plugin.source === "official"} statements={reads} sites={plugin.prices?.sites ?? []} />
      <p>{doneBy(plugin)}</p>
      {plugin.prices?.key && <PluginKey plugin={plugin} value={plugin.prices.key} />}
      {sure && <p>{reads ? tr("Lo que ya importaste se queda. Para leer más extractos de {name} habrá que instalarlo otra vez.", { name: plugin.name }) : tr("Se conservan los últimos precios, pero ya no llegarán nuevos.")}</p>}
      <button type="button" className="button danger outlined" disabled={remove.isPending} onClick={sure ? confirm : () => setSure(true)}>
        {sure ? tr("Sí, quitar {name}", { name: plugin.name }) : tr("Quitar")}
      </button>
    </div>
  );
}
