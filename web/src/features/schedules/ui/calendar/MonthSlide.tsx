import { useEffect, useLayoutEffect, useRef, useState, type PointerEvent, type ReactNode } from "react";
import { NO_BURST, swipeMove, wheelStep } from "../../model/gesture.ts";

type Props = { month: string; onMove: (months: number) => void; children: ReactNode };

/**
 * The grid of a month. The wheel or a finger over it go to the month beside it, which comes in from that side.
 * Outside of it the page scrolls as usual.
 */
export function MonthSlide({ month, onMove, children }: Props) {
  const area = useRef<HTMLDivElement>(null);
  const burst = useRef(NO_BURST);
  const move = useRef(onMove);
  const start = useRef<{ id: number; x: number; y: number } | null>(null);
  const pressed = useRef(false);
  const [seen, setSeen] = useState({ month, from: "" });
  if (seen.month !== month) setSeen({ month, from: month > seen.month ? "from-next" : "from-previous" });

  useLayoutEffect(() => {
    move.current = onMove;
  });

  // React listens to the wheel passively: to keep the page still, it has to be done here.
  useEffect(() => {
    const element = area.current!;
    function onWheel(e: WheelEvent) {
      const step = wheelStep(burst.current, { dx: e.deltaX, dy: e.deltaY, mode: e.deltaMode, ctrl: e.ctrlKey, time: e.timeStamp });
      burst.current = step.burst;
      if (step.ours) e.preventDefault();
      if (step.move) move.current(step.move);
    }
    element.addEventListener("wheel", onWheel, { passive: false });
    return () => element.removeEventListener("wheel", onWheel);
  }, []);

  // A day of another month that was pressed keeps the focus where it now is.
  useLayoutEffect(() => {
    if (pressed.current) area.current?.querySelector<HTMLElement>('[aria-pressed="true"]')?.focus({ preventScroll: true });
    pressed.current = false;
  }, [month]);

  function lift(e: PointerEvent) {
    const from = start.current;
    start.current = null;
    if (!from || from.id !== e.pointerId) return;
    const months = swipeMove(e.clientX - from.x, e.clientY - from.y);
    if (months) onMove(months);
  }

  return (
    <div
      ref={area}
      className="month-slide"
      // A second finger is a zoom, not a swipe.
      onPointerDown={(e) => (start.current = e.pointerType === "touch" && e.isPrimary ? { id: e.pointerId, x: e.clientX, y: e.clientY } : null)}
      onPointerUp={lift}
      onPointerCancel={() => (start.current = null)}
      onClickCapture={(e) => (pressed.current = !!(e.target as Element).closest(".outside"))}
    >
      <div key={month} className={seen.from}>
        {children}
      </div>
    </div>
  );
}
