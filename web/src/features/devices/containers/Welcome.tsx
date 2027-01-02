import { type ReactNode, useState } from "react";
import { tr } from "../../../shared/language/tr.ts";
import { Loading } from "../../../shared/ui/blocks/states.tsx";
import { useDevices } from "../facades/devices.ts";
import { goOnAlone, useIsAlone } from "../facades/welcome.ts";
import { Connect, type Step, Steps } from "./Connect.tsx";

/** For who opens Keel without anything in it: their data may already be in another device. `children`: what comes after choosing. */
export default function Welcome({ children }: { children: ReactNode }) {
  const { phase, isKnown } = useDevices();
  const [step, setStep] = useState<Step>();
  const wantsAlone = useIsAlone();
  if (!isKnown) return <Loading title={tr("Panel")} />;
  // While a sheet is open it stays, also when this device already shares.
  if (!step && (phase !== "alone" || wantsAlone)) return children;
  return (
    <div className="empty welcome">
      <h1>{tr("Keel en todos tus dispositivos")}</h1>
      <p>{tr("Ten lo mismo en el celular y en el computador. Keel lo guarda cifrado en tu Google Drive, en una carpeta que solo usa Keel. Ni Google ni nosotros podemos leerlo.")}</p>
      <p>{tr("Si ya usas Keel en otro dispositivo, entra con la misma cuenta de Google.")}</p>
      <div className="actions">
        <Connect onStep={setStep} />
        <button type="button" className="button quiet" onClick={goOnAlone}>
          {tr("Seguir sin cuenta")}
        </button>
      </div>
      <p className="muted">{tr("También puedes conectarlo después, en Ajustes, Datos.")}</p>
      <Steps step={step} isFirstVisit onClose={() => setStep(undefined)} />
    </div>
  );
}
