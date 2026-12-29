import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { today } from "../../../shared/lib/dates.ts";
import { useWide } from "../../../shared/lib/device/media.ts";
import { useCompany, useFindEgg } from "../facades/company.ts";
import { hash, screensOn, spotIn, type Box } from "../model/hiding.ts";
import "./companion.css";
import { tr } from "../../../shared/language/tr.ts";

const TOUCHED = "a, button, input, select, textarea, label, summary, svg, canvas, img, nav, aside, progress, meter, li, tr, [role=progressbar], dl > div";
/** With this much on a page, looking for room would be noticed. */
const TOO_MUCH = 1500;
const AIR = 6;
/** How many eggs were painted. */
const DIFFERENT = 5;

/** Everything that is read or touched, from the corner of the page. */
function takenIn(main: Element): Box[] | undefined {
  const boxes: Box[] = [];
  const { left: x, top: y } = main.getBoundingClientRect();
  const add = (r: DOMRect) => r.width && r.height && boxes.push({ left: r.left - x - AIR, top: r.top - y - AIR, right: r.right - x + AIR, bottom: r.bottom - y + AIR });
  for (const e of [...main.querySelectorAll(TOUCHED), ...document.querySelectorAll(":is(.ground, .edge) > svg")]) if (!e.matches(".egg")) add(e.getBoundingClientRect());
  const words = document.createTreeWalker(main, NodeFilter.SHOW_TEXT);
  const range = document.createRange();
  for (let n = words.nextNode(); n && boxes.length <= TOO_MUCH; n = words.nextNode()) {
    if (!n.textContent?.trim()) continue;
    range.selectNodeContents(n);
    for (const r of range.getClientRects()) add(r);
  }
  return boxes.length > TOO_MUCH ? undefined : boxes;
}

type Spot = { left: number; top: number };
type Hiding = { key: string; skipped: number };
const KEPT = "keel-egg";
/** How many screens were left behind today because it did not fit in them. */
function readHiding(key: string): Hiding {
  try {
    const kept = JSON.parse(localStorage.getItem(KEPT) ?? "null") as Hiding | null;
    if (kept?.key === key) return kept;
  } catch {
    // Something else is there: it starts over.
  }
  return { key, skipped: 0 };
}

export default function Egg({ path }: { path: string }) {
  const { eggs } = useCompany();
  const find = useFindEgg();
  const wide = useWide();
  const day = today();
  const key = `${day} ${eggs}`;
  const [hiding, setHiding] = useState(() => readHiding(key));
  const skipped = hiding.key === key ? hiding.skipped : 0;
  const screens = screensOn(day, eggs);
  const here = screens[skipped % screens.length] === path;
  const [spot, setSpot] = useState<Spot>();
  const [found, setFound] = useState<Spot & { which: number }>();

  function hide(next: Hiding) {
    localStorage.setItem(KEPT, JSON.stringify(next));
    setHiding(next);
  }

  useEffect(() => {
    if (!here) return;
    const main = document.querySelector("main")!;
    let timer: ReturnType<typeof setTimeout>;
    function look() {
      if (main.querySelector(".loading")) return;
      const taken = takenIn(main);
      const { width, height } = main.getBoundingClientRect();
      // On the phone, the bar is over the end of the page.
      const free = taken && spotIn({ left: 8, right: width - 8, top: 8, bottom: height - (wide ? 8 : 90) }, taken, hash(`${key} ${path}`));
      setSpot(free);
      if (!free) hide({ key, skipped: skipped + 1 });
    }
    // What arrives later may take its place.
    const wait = () => {
      clearTimeout(timer);
      timer = setTimeout(look, 400);
    };
    const changes = new MutationObserver(wait);
    changes.observe(main, { childList: true, subtree: true, characterData: true });
    const size = new ResizeObserver(wait);
    size.observe(main);
    wait();
    return () => {
      clearTimeout(timer);
      changes.disconnect();
      size.disconnect();
      setSpot(undefined);
    };
  }, [here, key, path, skipped, wide]);

  function onFind() {
    setFound({ ...spot!, which: eggs % DIFFERENT });
    setSpot(undefined);
    // Never twice in a row in the same screen.
    hide({ key: `${day} ${eggs + 1}`, skipped: screensOn(day, eggs + 1)[0] === path ? 1 : 0 });
    find();
  }
  return createPortal(
    <>
      {here && spot && <button type="button" className="egg" data-which={eggs % DIFFERENT} aria-label={tr("Huevo escondido")} style={spot} onClick={onFind} />}
      {found && <span className="egg found" data-which={found.which} style={{ left: found.left, top: found.top }} onAnimationEnd={() => setFound(undefined)} />}
    </>,
    document.querySelector("main")!,
  );
}
