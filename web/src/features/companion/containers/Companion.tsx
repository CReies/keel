import { useEffect, useEffectEvent, useRef } from "react";
import { createPortal } from "react-dom";
import { useStill } from "../../../shared/lib/device/media.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { useEffects, useShownMode } from "../../appearance/facades/preferences.ts";
import { setOut, useCompany, useMood } from "../facades/company.ts";
import { knowsDoor, setKnowsDoor, takeCare } from "../facades/den.ts";
import { useOwnPicture } from "../facades/friends.ts";
import type { Friend } from "../model/friends.ts";
import { Door } from "./Door.tsx";
import { Doorway } from "./doorway.ts";
import { PICTURES } from "./Mini.tsx";
import { Stage } from "./stage.ts";
import "./companion.css";
import { tr } from "../../../shared/language/tr.ts";

/** Who was chosen, on its own around the page. It only decorates: whoever does not see it misses nothing. */
export default function Companion({ friend, inChat }: { friend: Friend; inChat: boolean }) {
  const host = useRef<HTMLDivElement>(null);
  const door = useRef<SVGSVGElement>(null);
  const stage = useRef<Stage>(null);
  const mode = useShownMode();
  const sheet = PICTURES[mode];
  const picture = useOwnPicture(friend, mode) ?? sheet;
  const still = useStill();
  const quiet = useEffects() === "off" || still;
  const mood = useMood();
  const { name } = useCompany();

  const goHome = useEffectEvent(() => {
    setKnowsDoor("known");
    setOut("away");
    notify(tr("{name} está en casa. Para que salga, arrástrala desde su icono.", { name: name ?? tr("Tu mascota") }), async () => setOut("out"));
  });
  useEffect(() => {
    const s = new Stage(host.current!, friend, { door: new Doorway(door.current!), isNew: () => knowsDoor() === "new", onHome: goHome });
    const leave = takeCare({ hold: (at) => s.hold(at), letGo: (at) => s.letGo(at) });
    const root = document.documentElement;
    stage.current = s;
    root.setAttribute("data-companion", "");
    return () => {
      leave();
      s.close();
      stage.current = null;
      root.removeAttribute("data-companion");
    };
  }, [friend]);
  useEffect(() => stage.current?.wear(picture, sheet), [friend, picture, sheet]);
  useEffect(() => stage.current?.life.setStill(quiet), [friend, quiet]);
  useEffect(() => stage.current?.life.visit(inChat), [friend, inChat]);
  useEffect(() => stage.current?.life.feel(mood), [friend, mood]);

  return createPortal(
    <>
      <Door ref={door} />
      <div ref={host} className="companion" aria-hidden="true">
        <canvas />
        <span className="says" />
      </div>
    </>,
    document.body,
  );
}
