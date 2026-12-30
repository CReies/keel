import { useShownMode } from "../../appearance/facades/preferences.ts";
import dark from "../assets/portraits_dark.png";
import light from "../assets/portraits_light.png";
import { useOwnPicture } from "../facades/friends.ts";
import { COMPANIONS, HEIGHT, WIDTH } from "../model/companions.ts";
import { cellOf, type Friend } from "../model/friends.ts";

const PORTRAITS = { light, dark };

/** Who keeps the Banker company, as its icon: with its eyes shut while it is at home. */
export function Face({ friend, isHome, size = 28 }: { friend: Friend; isHome: boolean; size?: number }) {
  const mode = useShownMode();
  const own = useOwnPicture(friend, mode);
  if (friend.own) {
    const { column, columns } = cellOf(isHome ? "sleep0" : "sit0", friend);
    const tall = (size * HEIGHT) / WIDTH;
    return <span className="face own" aria-hidden="true" style={{ width: size, height: size, backgroundImage: `url("${own}")`, backgroundSize: `${size * columns}px ${tall}px`, backgroundPosition: `${-column * size}px center` }} />;
  }
  const column = COMPANIONS.findIndex((c) => c.id === friend.id);
  return <span className="face" aria-hidden="true" style={{ width: size, height: size, backgroundImage: `url("${PORTRAITS[mode]}")`, backgroundSize: `${size * COMPANIONS.length}px ${size * 2}px`, backgroundPosition: `${-column * size}px ${isHome ? -size : 0}px` }} />;
}
