import { lazy, Suspense } from "react";
import { useScene } from "../offline/look.ts";
import { useEffects, useStill } from "../shared/store.ts";
import { SCENE_HAS, type SceneId } from "../shared/themes.ts";

/**
 * What there is to see around the page: only whoever has it brings its drawings, and the page does not wait for them.
 * The room they take is already kept in `styles.css`, by the name of what there is.
 */
const load = () => import("./Adornments.tsx");
const Falling = lazy(async () => ({ default: (await load()).Falling }));
const Ends = lazy(async () => ({ default: (await load()).Ends }));
const CornerArt = lazy(async () => ({ default: (await load()).CornerArt }));
const Mini = lazy(async () => ({ default: (await load()).Mini }));

/** What goes by behind everything. It stops by itself when the page is not in sight. */
export function Behind() {
  const scene = useScene();
  const effects = useEffects();
  const still = useStill();
  const moves = effects === "on" && !still;
  return (
    <Suspense>
      {scene && moves && <Falling scene={scene} />}
    </Suspense>
  );
}

/** At the top, at the bottom and where the page ends. */
export function Around() {
  const scene = useScene();
  return <Suspense>{scene && <Ends scene={scene} />}</Suspense>;
}

/** Next to a leading figure. */
export function Corner() {
  const scene = useScene();
  return <Suspense>{scene && SCENE_HAS[scene].includes("corner") && <CornerArt scene={scene} />}</Suspense>;
}

export const MiniAdornments = ({ scene }: { scene: SceneId }) => (
  <Suspense>
    <Mini scene={scene} />
  </Suspense>
);
