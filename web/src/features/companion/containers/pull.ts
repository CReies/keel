import { useRef, type MouseEvent, type PointerEvent } from "react";
import { useOut } from "../facades/company.ts";
import { carry, letGo } from "../facades/den.ts";

/** From here on, it is not a touch. */
const PULLED = 8;

/** For the icon where the companion lives: from there it is pulled out, and a touch still does what it did. */
export function usePull() {
  const isHome = useOut() === "away";
  const from = useRef<{ x: number; y: number; isPulled: boolean }>(undefined);
  const events = {
    draggable: false,
    style: isHome ? { touchAction: "none" } : undefined,
    onPointerDown(e: PointerEvent) {
      from.current = isHome && e.button === 0 ? { x: e.clientX, y: e.clientY, isPulled: false } : undefined;
    },
    onPointerMove(e: PointerEvent) {
      const start = from.current;
      if (!start) return;
      if (!start.isPulled && Math.hypot(e.clientX - start.x, e.clientY - start.y) < PULLED) return;
      if (!start.isPulled) e.currentTarget.setPointerCapture(e.pointerId);
      start.isPulled = true;
      carry({ x: e.clientX, y: e.clientY });
    },
    onPointerUp() {
      letGo();
      // The click comes after, and it still has to know.
      setTimeout(() => (from.current = undefined));
    },
    onPointerCancel() {
      letGo();
      from.current = undefined;
    },
    onContextMenu: (e: MouseEvent) => from.current && e.preventDefault(),
  };
  return { isHome, wasPulled: () => from.current?.isPulled ?? false, events };
}
