import { useEffect, useRef } from "react";
import { createPortal } from "react-dom";
import { useStill } from "../../../shared/lib/device/media.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { useEffects, useShownMode } from "../../appearance/facades/preferences.ts";
import { setOut, useCompany, useMood } from "../facades/company.ts";
import { useOwnPicture } from "../facades/friends.ts";
import type { Friend } from "../model/friends.ts";
import { PICTURES } from "./Mini.tsx";
import { Stage } from "./stage.ts";
import "./companion.css";
import { tr } from "../../../shared/language/tr.ts";

/** Who was chosen, on its own around the page. It only decorates: whoever does not see it misses nothing. */
export default function Companion({ friend, inChat }: { friend: Friend; inChat: boolean }) {
  const host = useRef<HTMLDivElement>(null);
  const stage = useRef<Stage>(null);
  const mode = useShownMode();
  const sheet = PICTURES[mode];
  const picture = useOwnPicture(friend, mode) ?? sheet;
  const still = useStill();
  const quiet = useEffects() === "off" || still;
  const mood = useMood();
  const { name } = useCompany();

  useEffect(() => {
    const s = new Stage(host.current!, friend);
    const root = document.documentElement;
    stage.current = s;
    root.setAttribute("data-companion", "");
    return () => {
      s.close();
      stage.current = null;
      root.removeAttribute("data-companion");
    };
  }, [friend]);
  useEffect(() => stage.current?.wear(picture, sheet), [friend, picture, sheet]);
  useEffect(() => stage.current?.life.setStill(quiet), [friend, quiet]);
  useEffect(() => stage.current?.life.visit(inChat), [friend, inChat]);
  useEffect(() => stage.current?.life.feel(mood), [friend, mood]);

  function putAway() {
    setOut("away");
    notify(tr("{name} te espera en Ajustes → Banker", { name: name ?? tr("Tu mascota") }), async () => setOut("out"));
  }
  return createPortal(
    <div ref={host} className="companion" aria-hidden="true">
      <canvas />
      <span className="says" />
      <button type="button" tabIndex={-1} className="put-away" onClick={putAway}>
        {tr("Guardar")}
      </button>
    </div>,
    document.body,
  );
}
