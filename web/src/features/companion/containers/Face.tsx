import { useShownMode } from "../../appearance/facades/preferences.ts";
import dark from "../assets/portraits_dark.png";
import light from "../assets/portraits_light.png";
import { useOwnPicture } from "../facades/friends.ts";
import { COMPANIONS, HEIGHT, WIDTH } from "../model/companions.ts";
import { cellOf, type Friend } from "../model/friends.ts";

const PORTRAITS = { light, dark };
const SIZE = 28;

/** Who keeps the Banker company, as its icon: with its eyes shut while it is at home. */
export function Face({ friend, isHome }: { friend: Friend; isHome: boolean }) {
  const mode = useShownMode();
  const own = useOwnPicture(friend, mode);
  if (friend.own) {
    const { column, columns } = cellOf(isHome ? "sleep0" : "sit0", friend);
    const tall = (SIZE * HEIGHT) / WIDTH;
    return <span className="face own" aria-hidden="true" style={{ backgroundImage: `url("${own}")`, backgroundSize: `${SIZE * columns}px ${tall}px`, backgroundPosition: `${-column * SIZE}px center` }} />;
  }
  const column = COMPANIONS.findIndex((c) => c.id === friend.id);
  return <span className="face" aria-hidden="true" style={{ backgroundImage: `url("${PORTRAITS[mode]}")`, backgroundSize: `${SIZE * COMPANIONS.length}px ${SIZE * 2}px`, backgroundPosition: `${-column * SIZE}px ${isHome ? -SIZE : 0}px` }} />;
}
