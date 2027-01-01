import { useEffect, useState } from "react";
import { shortDate, dayOf, timeOf } from "../../../shared/lib/dates.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { prepareGoogle, useConnect, useDevices, useReconnect } from "../facades/devices.ts";
import { useLeave } from "../facades/drive.ts";
import { reason } from "../model/words.ts";
import { Clashes } from "./Clashes.tsx";
import { Enter } from "./Enter.tsx";
import { InDrive } from "./InDrive.tsx";
import { FirstOne } from "./FirstOne.tsx";

/** The finances in every device of the person, through their own Google Drive. */
export default function Devices() {
  const { phase } = useDevices();
  const connect = useConnect();
  const [step, setStep] = useState<"new" | "locked">();
  const isAlone = phase === "alone";
  // Whoever does not share has nothing to do with Google until they ask for it.
  useEffect(() => void (isAlone || prepareGoogle()), [isAlone]);
  const start = () => connect.mutate(undefined, { onSuccess: (state) => state !== "open" && setStep(state) });
  const close = () => setStep(undefined);
  return (
    <section>
      <h2>{tr("Tus dispositivos")}</h2>
      {isAlone ? (
        <>
          <p className="muted">{tr("Ten lo mismo en el celular y en el computador. Keel lo guarda cifrado en tu Google Drive, en una carpeta que solo usa Keel. Ni Google ni nosotros podemos leerlo.")}</p>
          <button type="button" className="button" disabled={connect.isPending} onClick={start}>
            {connect.isPending ? tr("Conectando…") : tr("Conectar Google Drive")}
          </button>
          {connect.isError && <p role="alert">{reason(connect.error)}</p>}
        </>
      ) : (
        <Status onTaken={() => setStep("locked")} />
      )}
      <Sheet title={tr("Protege tus datos")} open={step === "new"} onClose={close}>
        <FirstOne onDone={close} />
      </Sheet>
      <Sheet title={tr("Abre tus datos")} open={step === "locked"} onClose={close}>
        <Enter onDone={close} />
      </Sheet>
    </section>
  );
}

function Status({ onTaken }: { onTaken: () => void }) {
  const { phase, at } = useDevices();
  const when = at && `${shortDate(dayOf(at / 1000))}, ${timeOf(at / 1000)}`;
  const texts = {
    alone: "",
    saved: when ? tr("Guardado en Drive. Última vez: {when}", { when }) : tr("Guardado en Drive"),
    pending: tr("Hay cambios sin subir. Se suben solos en unos segundos."),
    syncing: tr("Sincronizando…"),
    login: tr("Google pide entrar de nuevo cada hora. Mientras tanto, todo se guarda en este dispositivo."),
    offline: tr("Sin conexión con Google. Todo se guarda en este dispositivo y se sube después."),
    full: tr("Tu Google Drive está lleno. Libera espacio e intenta de nuevo."),
    waiting: tr("Tu primer dispositivo todavía no ha terminado de subir los datos. Abre Keel allí."),
    taken: tr("Tu Google Drive tiene datos de Keel con otra frase. Entra con ella."),
    erased: tr("Los datos de Keel en Drive se borraron desde otro dispositivo. Este conserva los suyos."),
    newer: tr("Otro dispositivo usa una versión más nueva de Keel. Actualiza este."),
    failed: tr("No se pudo sincronizar. Keel lo intenta de nuevo en un minuto."),
  };
  return (
    <>
      <output>{texts[phase]}</output>
      <Clashes />
      <Next onTaken={onTaken} />
      {phase !== "erased" && <InDrive />}
    </>
  );
}

/** What is left for the person to do. */
function Next({ onTaken }: { onTaken: () => void }) {
  const { phase } = useDevices();
  const again = useReconnect();
  const leave = useLeave();
  if (phase === "taken") {
    return (
      <button type="button" className="button" onClick={onTaken}>
        {tr("Entrar con la frase")}
      </button>
    );
  }
  if (phase === "erased") {
    return (
      <button type="button" className="button" disabled={leave.isPending} onClick={() => leave.mutate()}>
        {tr("Seguir sin sincronizar")}
      </button>
    );
  }
  return (
    <>
      <button type="button" className="button" disabled={again.isPending || phase === "syncing"} onClick={() => again.mutate()}>
        {phase === "login" ? tr("Reconectar con Google") : tr("Sincronizar ahora")}
      </button>
      {again.isError && <p role="alert">{reason(again.error)}</p>}
    </>
  );
}
