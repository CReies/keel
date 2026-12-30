import type { ReactNode } from "react";
import { ScreenTitle } from "../../../shared/ui/elements/ScreenTitle.tsx";
import { openHere, usePlace } from "../facades/place.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Keel is in a single tab at a time: two would write over each other. */
export default function Elsewhere({ children }: { children: ReactNode }) {
  const place = usePlace();
  if (place === "here" || place === "opening") return children;
  const isFailed = place === "failed";
  return (
    <>
      <ScreenTitle>{tr("Keel")}</ScreenTitle>
      <div className="empty" role="alert">
        <p>{isFailed ? tr("Keel no pudo abrir tus datos en este navegador. Prueba con otro navegador o sin el modo privado.") : tr("Keel está abierto en otra pestaña.")}</p>
        <button type="button" className="button strong" onClick={() => openHere(true)}>
          {isFailed ? tr("Reintentar") : tr("Usar aquí")}
        </button>
      </div>
    </>
  );
}
