import { useEffect, useState } from "react";
import { useScene } from "../facades/look.ts";
import { useEffects } from "../facades/preferences.ts";
import { useStill } from "../../../shared/lib/device/media.ts";
import { SCENE_HAS } from "../model/themes.ts";
import { CornerArt, Ends, Falling } from "./Adornments.tsx";

/**
 * What there is to see around the page, only for whoever has it. Its drawings come with the rest: in a file of their
 * own, the first one was also split in two, and Keel took longer to open for everyone.
 */

let started = false;
/** Once the browser has nothing else to do: the page never waits for them. Their room is already kept in `styles.css`. */
function useStarted() {
  const [now, setNow] = useState(started);
  useEffect(() => {
    if (now) return;
    const start = () => setNow((started = true));
    if (!window.requestIdleCallback) {
      const timer = setTimeout(start, 300);
      return () => clearTimeout(timer);
    }
    const waiting = requestIdleCallback(start, { timeout: 2000 });
    return () => cancelIdleCallback(waiting);
  }, [now]);
  return now;
}

/** What goes by behind everything. It stops by itself when the page is not in sight. */
export function Behind() {
  const scene = useScene();
  const effects = useEffects();
  const still = useStill();
  const moves = useStarted() && effects === "on" && !still;
  return scene && moves && <Falling scene={scene} />;
}

/** At the top, at the bottom and where the page ends. */
export function Around() {
  const scene = useScene();
  const ready = useStarted();
  return ready && scene && <Ends scene={scene} />;
}

/** Next to a leading figure. */
export function Corner() {
  const scene = useScene();
  const ready = useStarted();
  return ready && scene && SCENE_HAS[scene].includes("corner") && <CornerArt scene={scene} />;
}
