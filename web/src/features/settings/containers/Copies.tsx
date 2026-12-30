import { useState } from "react";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useDownload, useRestore } from "../facades/copies.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Without a server, the copies are files that each person keeps. */
export default function Copies() {
  const download = useDownload();
  const restore = useRestore();
  const [file, setFile] = useState<File>();
  const failed = () => notify(tr("Ese archivo no es una copia de Keel o está dañado. No cambió nada."));
  function putBack() {
    if (!file) return;
    restore.mutate(file, { onSuccess: () => notify(tr("Copia restaurada")), onError: failed, onSettled: () => setFile(undefined) });
  }
  return (
    <section>
      <h2>{tr("Copias de seguridad")}</h2>
      <p className="muted">{tr("Tus datos solo están en este navegador. Descarga una copia de vez en cuando: si borras los datos del navegador, es lo único que queda.")}</p>
      <button type="button" className="button" disabled={download.isPending} onClick={() => download.mutate(undefined, { onError: () => notify(tr("No se pudo hacer la copia. Intenta de nuevo.")) })}>
        {download.isPending ? tr("Copiando…") : tr("Descargar una copia")}
      </button>
      <label className="button quiet">
        {tr("Restaurar una copia")}
        <input
          type="file"
          className="sr-only"
          accept=".db"
          onChange={(e) => {
            setFile(e.target.files?.[0]);
            e.target.value = "";
          }}
        />
      </label>
      <Sheet title={tr("Restaurar una copia")} open={!!file} onClose={() => setFile(undefined)}>
        <p>{tr("Lo que hay ahora en este navegador se reemplaza por lo que tiene {name}.", { name: file?.name ?? "" })}</p>
        <button type="button" className="button danger" disabled={restore.isPending} onClick={putBack}>
          {restore.isPending ? tr("Restaurando…") : tr("Sí, reemplazar todo")}
        </button>
      </Sheet>
    </section>
  );
}
