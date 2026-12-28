import { useState } from "react";
import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";
import type { PluginPreview } from "../../../api/types/PluginPreview";
import { messageOf } from "../../../shared/lib/errors.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { useInstallFile, useInstallOffer, useRemovePlugin } from "../facades/plugins.ts";
import { listed } from "../model/plugins.ts";
import { About } from "../ui/About.tsx";

export type ChosenFile = { file: File; preview: PluginPreview };

export function InstallOffer({ offer, onDone }: { offer: OfferedPlugin; onDone: () => void }) {
  const install = useInstallOffer();
  return (
    <div className="form">
      <About version={offer.version} author={offer.author} official />
      <InstallFoot label="Instalar" busy={install.isPending} error={install.error} onCancel={onDone} onInstall={() => install.mutate(offer.id, { onSuccess: () => finish(offer.name, onDone) })} />
    </div>
  );
}

export function InstallFile({ chosen: { file, preview }, onDone }: { chosen: ChosenFile; onDone: () => void }) {
  const install = useInstallFile();
  const { plugin, replaces } = preview;
  return (
    <div className="form">
      <About version={plugin.version} author={plugin.author} official={false} />
      <p>
        Lee {listed(plugin.products.map((p) => p.name))}.{replaces && ` Reemplaza la versión ${replaces} que ya tienes.`}
      </p>
      <InstallFoot label={replaces ? "Reemplazar" : "Instalar"} busy={install.isPending} error={install.error} onCancel={onDone} onInstall={() => install.mutate(file, { onSuccess: () => finish(plugin.name, onDone) })} />
    </div>
  );
}

function finish(name: string, onDone: () => void) {
  onDone();
  notify(`${name} instalado`);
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
        {busy ? "Instalando…" : label}
      </button>
      <button type="button" className="button quiet" onClick={onCancel}>
        Cancelar
      </button>
    </footer>
  );
}

export function InstalledPlugin({ plugin, onDone }: { plugin: Plugin; onDone: () => void }) {
  const [sure, setSure] = useState(false);
  const remove = useRemovePlugin();
  function confirm() {
    remove.mutate(plugin.id, {
      onSuccess() {
        onDone();
        notify(`${plugin.name} se quitó`);
      },
      onError: notifyError,
    });
  }
  return (
    <div className="form">
      <About version={plugin.version} author={plugin.author} official={plugin.source === "official"} />
      <p>Lee {listed(plugin.products.map((p) => p.name))}.</p>
      {sure && <p>Lo que ya importaste se queda. Para leer más extractos de {plugin.name} habrá que instalarlo otra vez.</p>}
      <button type="button" className="button danger outlined" disabled={remove.isPending} onClick={sure ? confirm : () => setSure(true)}>
        {sure ? `Sí, quitar ${plugin.name}` : "Quitar"}
      </button>
    </div>
  );
}
