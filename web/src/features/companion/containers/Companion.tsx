import { useEffect, useRef } from "react";
import { createPortal } from "react-dom";
import { useStill } from "../../../shared/lib/media.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { useEffects, useShownMode } from "../../appearance/facades/preferences.ts";
import { setOut, useCompany, useMood } from "../facades/company.ts";
import type { CompanionId } from "../model/companions.ts";
import { PICTURES } from "./Mini.tsx";
import { Stage } from "./stage.ts";
import "./companion.css";

/** Who was chosen, on its own around the page. It only decorates: whoever does not see it misses nothing. */
export default function Companion({ id, inChat }: { id: CompanionId; inChat: boolean }) {
  const host = useRef<HTMLDivElement>(null);
  const stage = useRef<Stage>(null);
  const picture = PICTURES[useShownMode()];
  const still = useStill();
  const quiet = useEffects() === "off" || still;
  const mood = useMood();
  const { name } = useCompany();

  useEffect(() => {
    const s = new Stage(host.current!, id);
    const root = document.documentElement;
    stage.current = s;
    root.setAttribute("data-companion", "");
    return () => {
      s.close();
      stage.current = null;
      root.removeAttribute("data-companion");
    };
  }, [id]);
  useEffect(() => stage.current?.wear(picture), [id, picture]);
  useEffect(() => stage.current?.life.setStill(quiet), [id, quiet]);
  useEffect(() => stage.current?.life.visit(inChat), [id, inChat]);
  useEffect(() => stage.current?.life.feel(mood), [id, mood]);

  function putAway() {
    setOut("away");
    notify(`${name ?? "Tu mascota"} te espera en Ajustes → Banker`, async () => setOut("out"));
  }
  return createPortal(
    <div ref={host} className="companion" aria-hidden="true">
      <canvas />
      <span className="says" />
      <button type="button" tabIndex={-1} className="put-away" onClick={putAway}>
        Guardar
      </button>
    </div>,
    document.body,
  );
}
