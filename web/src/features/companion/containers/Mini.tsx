import type { Frame } from "../../../api/types/companion/Frame";
import { useShownMode } from "../../appearance/facades/preferences.ts";
import dark from "../assets/companions_dark.png";
import light from "../assets/companions_light.png";
import { useOwnPicture } from "../facades/friends.ts";
import { cellOf, type Friend } from "../model/friends.ts";
import { TALL, WIDE } from "../model/world.ts";

export const PICTURES = { light, dark };

/** One of them, quiet. */
export function Mini({ friend, frame }: { friend: Friend; frame: Frame }) {
  const mode = useShownMode();
  const picture = useOwnPicture(friend, mode) ?? PICTURES[mode];
  const { column, row, columns, rows } = cellOf(frame, friend);
  return (
    <span
      className="companion-mini"
      style={{
        width: WIDE,
        height: TALL,
        backgroundImage: `url("${picture}")`,
        backgroundSize: `${WIDE * columns}px ${TALL * rows}px`,
        backgroundPosition: `${-column * WIDE}px ${-row * TALL}px`,
      }}
    />
  );
}
