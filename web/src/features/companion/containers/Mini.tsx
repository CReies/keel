import { useShownMode } from "../../appearance/facades/preferences.ts";
import dark from "../assets/companions_dark.png";
import light from "../assets/companions_light.png";
import { COMPANIONS, FRAMES, type CompanionId, type Frame } from "../model/companions.ts";
import { cellOf } from "../model/pictures.ts";
import { TALL, WIDE } from "../model/world.ts";

export const PICTURES = { light, dark };

/** One of them, quiet. */
export function Mini({ id, frame }: { id: CompanionId; frame: Frame }) {
  const picture = PICTURES[useShownMode()];
  const { column, row } = cellOf(frame, id);
  return (
    <span
      className="companion-mini"
      style={{
        width: WIDE,
        height: TALL,
        backgroundImage: `url("${picture}")`,
        backgroundSize: `${WIDE * FRAMES.length}px ${TALL * (COMPANIONS.length + 1)}px`,
        backgroundPosition: `${-column * WIDE}px ${-row * TALL}px`,
      }}
    />
  );
}
