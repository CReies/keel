import { useState } from "react";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useAskToKeep, useDevices, useDownload, useDownloadBefore, useKept, useRestore } from "../facades/copies.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Without a server, the copies are files that each person keeps. */
export default function Copies() {
  const download = useDownload();
  const before = useDownloadBefore();
  const isAlone = useDevices().phase === "alone";
  const restore = useRestore();
  const [file, setFile] = useState<File>();
  const noCopy = () => notify(tr("No se pudo hacer la copia. Intenta de nuevo."));
  const failed = () => notify(tr("Ese archivo no es una copia de Keel o está dañado. No cambió nada."));
  function putBack() {
    if (!file) return;
    restore.mutate(file, { onSuccess: () => notify(tr("Copia restaurada")), onError: failed, onSettled: () => setFile(undefined) });
  }
  return (
    <section>
      <h2>{tr("Copias de seguridad")}</h2>
      <p className="muted">{isAlone ? tr("Tus datos solo están en este navegador. Descarga una copia de vez en cuando: si borras los datos del navegador, es lo único que queda.") : tr("Tus datos están en tus dispositivos y en tu Google Drive. Una copia aparte te sirve si algo sale mal.")}</p>
      <Kept />
      <button type="button" className="button" disabled={download.isPending} onClick={() => download.mutate(undefined, { onError: noCopy })}>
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
      <details>
        <summary>{tr("Si algo salió mal")}</summary>
        <p className="muted">{tr("Antes de importar, restaurar o eliminar todo, Keel guarda cómo estaban tus datos. Solo queda la última vez.")}</p>
        <button type="button" className="button quiet" onClick={() => before.mutate(undefined, { onError: noCopy, onSuccess: (found) => !found && notify(tr("Todavía no hay ninguna.")) })}>
          {tr("Descargar la copia anterior")}
        </button>
      </details>
      <Sheet title={tr("Restaurar una copia")} open={!!file} onClose={() => setFile(undefined)}>
        <p>{tr("Lo que hay ahora en este navegador se reemplaza por lo que tiene {name}.", { name: file?.name ?? "" })}</p>
        {!isAlone && <p>{tr("Este dispositivo dejará de sincronizarse. Los demás siguen igual.")}</p>}
        <button type="button" className="button danger" disabled={restore.isPending} onClick={putBack}>
          {restore.isPending ? tr("Restaurando…") : tr("Sí, reemplazar todo")}
        </button>
      </Sheet>
    </section>
  );
}

function Kept() {
  const kept = useKept();
  const ask = useAskToKeep();
  const refused = () => notify(tr("El navegador no lo prometió. Instala Keel o descarga copias seguido."));
  if (kept !== false) return null;
  return (
    <>
      <p>{tr("Este navegador puede borrar tus datos si le falta espacio o si pasas mucho tiempo sin abrir Keel. Instalarlo en la pantalla de inicio ayuda a conservarlos.")}</p>
      <button type="button" className="button quiet" disabled={ask.isPending} onClick={() => ask.mutate(undefined, { onSuccess: (ok) => !ok && refused(), onError: refused })}>
        {tr("Pedirle que los conserve")}
      </button>
    </>
  );
}
