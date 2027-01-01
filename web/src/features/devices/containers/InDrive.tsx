import { useState } from "react";
import { tr } from "../../../shared/language/tr.ts";
import { dayOf, shortDate, timeOf } from "../../../shared/lib/dates.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useDriveCopies, useErase, useLeave, useSaveCopy } from "../facades/drive.ts";
import { reason } from "../model/words.ts";

/** What there is in Drive, and how to stop using it. */
export function InDrive() {
  const leave = useLeave();
  const [isErasing, setIsErasing] = useState(false);
  return (
    <details>
      <summary>{tr("Copias y opciones de Drive")}</summary>
      <DriveCopies />
      <p className="muted">{tr("Si dejas de sincronizar, este dispositivo conserva sus datos y sigue por su cuenta.")}</p>
      <button type="button" className="button quiet" disabled={leave.isPending} onClick={() => leave.mutate(undefined, { onSuccess: () => notify(tr("Este dispositivo ya no sincroniza")) })}>
        {tr("Dejar de sincronizar")}
      </button>
      <button type="button" className="button danger" onClick={() => setIsErasing(true)}>
        {tr("Borrar todo de Google Drive")}
      </button>
      <Sheet title={tr("Borrar todo de Google Drive")} open={isErasing} onClose={() => setIsErasing(false)}>
        <Erase onDone={() => setIsErasing(false)} />
      </Sheet>
    </details>
  );
}

function DriveCopies() {
  const copies = useDriveCopies();
  const take = useSaveCopy();
  const failed = copies.error ?? take.error;
  return (
    <>
      <p className="muted">{tr("Mientras sincroniza, Keel deja copias completas en Drive. Descarga una para restaurarla o guardarla.")}</p>
      {copies.data ? (
        <ul>
          {copies.data.map((c) => (
            <li key={c.name} className="line">
              {shortDate(dayOf(c.at / 1000))}, {timeOf(c.at / 1000)}
              <button type="button" className="button quiet" disabled={take.isPending} onClick={() => take.mutate(c)}>
                {tr("Descargar")}
              </button>
            </li>
          ))}
        </ul>
      ) : (
        <button type="button" className="button quiet" disabled={copies.isPending} onClick={() => copies.mutate()}>
          {tr("Ver las copias")}
        </button>
      )}
      {failed && <p role="alert">{reason(failed)}</p>}
    </>
  );
}

/** It cannot be undone: that is why it is said before what stays and what does not. */
export function Erase({ onDone }: { onDone: () => void }) {
  const erase = useErase();
  return (
    <>
      <p>{tr("Se borran los datos y las copias que Keel guardó en tu Google Drive. No se pueden recuperar.")}</p>
      <p>{tr("Cada dispositivo conserva lo que tiene ahora y deja de sincronizar.")}</p>
      {erase.isError && <p role="alert">{reason(erase.error)}</p>}
      <button
        type="button"
        className="button danger"
        disabled={erase.isPending}
        onClick={() =>
          erase.mutate(undefined, {
            onSuccess() {
              onDone();
              notify(tr("Keel ya no tiene nada en tu Google Drive"));
            },
          })
        }
      >
        {erase.isPending ? tr("Borrando…") : tr("Sí, borrar todo")}
      </button>
    </>
  );
}
