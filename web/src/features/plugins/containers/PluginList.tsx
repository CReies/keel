import "./plugins.css";
import { useRef, useState } from "react";
import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useInstallOffer, useOffers, usePlugins, usePreviewFile } from "../facades/plugins.ts";
import { available, summaryOf, withUpdates } from "../model/plugins.ts";
import { PluginRow } from "../ui/PluginRow.tsx";
import { InstalledPlugin, InstallFile, InstallOffer, type ChosenFile } from "./PluginSheets.tsx";

type Shown = { of: "installed"; plugin: Plugin } | { of: "offer"; offer: OfferedPlugin } | { of: "file"; chosen: ChosenFile };

const titleOf = (s: Shown) => (s.of === "installed" ? s.plugin.name : `Instalar «${s.of === "offer" ? s.offer.name : s.chosen.preview.plugin.name}»`);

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
        <p className="muted">Enseñan a Keel a leer los extractos de tus bancos. Corren aislados: solo ven el archivo que les das y no tienen internet.</p>
      </section>
      <section>
        <h2>Instalados</h2>
        {!installed.length && <p className="muted">Aún no hay ninguno. Instala los de tus bancos.</p>}
        <ul className="item-list">
          {installed.map(({ plugin, update }) =>
            update ? (
              <PluginRow key={plugin.id} name={plugin.name} about={summaryOf(plugin, update)}>
                <Update plugin={plugin} version={update} />
              </PluginRow>
            ) : (
              <PluginRow key={plugin.id} name={plugin.name} about={summaryOf(plugin)} onOpen={() => show({ of: "installed", plugin })} />
            ),
          )}
        </ul>
      </section>
      <section>
        <h2>Disponibles</h2>
        <Offers q={offers} onChoose={(offer) => show({ of: "offer", offer })} />
      </section>
      <section>
        <ChooseFile onChosen={(chosen) => show({ of: "file", chosen })} />
      </section>
      <Sheet title={shown ? titleOf(shown) : ""} open={open} onClose={close}>
        {shown?.of === "installed" && <InstalledPlugin plugin={shown.plugin} onDone={close} />}
        {shown?.of === "offer" && <InstallOffer offer={shown.offer} onDone={close} />}
        {shown?.of === "file" && <InstallFile chosen={shown.chosen} onDone={close} />}
      </Sheet>
    </>
  );
}

function Update({ plugin, version }: { plugin: Plugin; version: string }) {
  const install = useInstallOffer();
  const update = () => install.mutate(plugin.id, { onSuccess: () => notify(`${plugin.name} quedó en la versión ${version}`), onError: notifyError });
  return (
    <button type="button" className="button strong" aria-label={`Actualizar ${plugin.name}`} disabled={install.isPending} onClick={update}>
      {install.isPending ? "Actualizando…" : "Actualizar"}
    </button>
  );
}

function Offers({ q, onChoose }: { q: ReturnType<typeof useOffers>; onChoose: (o: OfferedPlugin) => void }) {
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const list = available(q.data);
  if (!list.length) return <p className="muted">Ya tienes todos los de la lista oficial.</p>;
  return (
    <ul className="item-list">
      {list.map((o) => (
        <PluginRow key={o.id} name={o.name} about={o.description}>
          <button type="button" className="button quiet" aria-label={`Instalar ${o.name}`} onClick={() => onChoose(o)}>
            Instalar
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
        aria-label="Archivo del plugin"
        onChange={(e) => {
          choose(e.target.files?.[0]);
          // Choosing the same one again has to be noticed.
          e.target.value = "";
        }}
      />
      <button type="button" className="button" disabled={read.isPending} onClick={() => input.current?.click()}>
        {read.isPending ? "Leyendo…" : "Instalar desde un archivo"}
      </button>
    </>
  );
}
