import "./plugins.css";
import { useRef, useState } from "react";
import type { OfferedPlugin } from "../../../api/types/plugins/OfferedPlugin";
import type { Plugin } from "../../../api/types/plugins/Plugin";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useInstallOffer, useOffers, usePlugins, usePreviewFile } from "../facades/plugins.ts";
import { available, summaryOf, withUpdates } from "../model/plugins.ts";
import { PluginRow } from "../ui/PluginRow.tsx";
import { InstalledPlugin, InstallFile, InstallOffer, type ChosenFile } from "./PluginSheets.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Shown = { of: "installed"; plugin: Plugin } | { of: "offer" | "update"; offer: OfferedPlugin } | { of: "file"; chosen: ChosenFile };

function titleOf(s: Shown) {
  if (s.of === "installed") return s.plugin.name;
  if (s.of === "update") return tr("Actualizar «{name}»", { name: s.offer.name });
  return tr("Instalar «{value}»", { value: s.of === "file" ? s.chosen.preview.plugin.name : s.offer.name });
}

/** Only the administrator gets here. */
export default function PluginList() {
  const plugins = usePlugins();
  const offers = useOffers();
  const [shown, setShown] = useState<Shown>();
  const [open, setOpen] = useState(false);
  const show = (s: Shown) => {
    setShown(s);
    setOpen(true);
  };
  const close = () => setOpen(false);
  if (plugins.isPending) return <Loading />;
  if (plugins.isError) return <Failure error={plugins.error} onRetry={() => void plugins.refetch()} />;
  const installed = withUpdates(plugins.data.installed, offers.data ?? []);
  return (
    <>
      <section>
        <p className="muted">{tr("Enseñan a Keel a leer los extractos de tus bancos y plataformas, y a saber cuánto vale lo que tienes. Corren aislados y no tienen internet.")}</p>
      </section>
      <section>
        <h2>{tr("Instalados")}</h2>
        {!installed.length && <p className="muted">{tr("Aún no hay ninguno. Instala los de tus bancos.")}</p>}
        <ul className="item-list">
          {installed.map(({ plugin, update }) =>
            update ? (
              <PluginRow key={plugin.id} name={plugin.name} about={summaryOf(plugin, update.version)}>
                <Update offer={update} onAsk={() => show({ of: "update", offer: update })} />
              </PluginRow>
            ) : (
              <PluginRow key={plugin.id} name={plugin.name} about={summaryOf(plugin)} onOpen={() => show({ of: "installed", plugin })} />
            ),
          )}
        </ul>
      </section>
      <section>
        <h2>{tr("Disponibles")}</h2>
        <Offers q={offers} onChoose={(offer) => show({ of: "offer", offer })} />
      </section>
      <section>
        <ChooseFile onChosen={(chosen) => show({ of: "file", chosen })} />
      </section>
      <Sheet title={shown ? titleOf(shown) : ""} open={open} onClose={close}>
        {shown?.of === "installed" && <InstalledPlugin plugin={plugins.data.installed.find((p) => p.id === shown.plugin.id) ?? shown.plugin} onDone={close} />}
        {(shown?.of === "offer" || shown?.of === "update") && <InstallOffer offer={shown.offer} onDone={close} />}
        {shown?.of === "file" && <InstallFile chosen={shown.chosen} onDone={close} />}
      </Sheet>
    </>
  );
}

/** With one touch, unless it wants to ask another site: that is seen first. */
function Update({ offer, onAsk }: { offer: OfferedPlugin; onAsk: () => void }) {
  const install = useInstallOffer();
  const update = () => install.mutate({ id: offer.id, sites: [] }, { onSuccess: () => notify(tr("{name} quedó en la versión {version}", { name: offer.name, version: offer.version })), onError: notifyError });
  return (
    <button type="button" className="button strong" aria-label={tr("Actualizar {name}", { name: offer.name })} disabled={install.isPending} onClick={offer.new_sites.length ? onAsk : update}>
      {install.isPending ? tr("Actualizando…") : tr("Actualizar")}
    </button>
  );
}

function Offers({ q, onChoose }: { q: ReturnType<typeof useOffers>; onChoose: (o: OfferedPlugin) => void }) {
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const list = available(q.data);
  if (!list.length) return <p className="muted">{tr("Ya tienes todos los de la lista oficial.")}</p>;
  return (
    <ul className="item-list">
      {list.map((o) => (
        <PluginRow key={o.id} name={o.name} about={o.description}>
          <button type="button" className="button quiet" aria-label={tr("Instalar {name}", { name: o.name })} onClick={() => onChoose(o)}>
            {tr("Instalar")}
          </button>
        </PluginRow>
      ))}
    </ul>
  );
}

function ChooseFile({ onChosen }: { onChosen: (c: ChosenFile) => void }) {
  const input = useRef<HTMLInputElement>(null);
  const read = usePreviewFile();
  const choose = (file: File | undefined) => file && read.mutate(file, { onSuccess: (preview) => onChosen({ file, preview }), onError: notifyError });
  return (
    <>
      <input
        ref={input}
        type="file"
        hidden
        aria-label={tr("Archivo del plugin")}
        onChange={(e) => {
          choose(e.target.files?.[0]);
          // Choosing the same one again has to be noticed.
          e.target.value = "";
        }}
      />
      <button type="button" className="button" disabled={read.isPending} onClick={() => input.current?.click()}>
        {read.isPending ? tr("Leyendo…") : tr("Instalar desde un archivo")}
      </button>
    </>
  );
}
