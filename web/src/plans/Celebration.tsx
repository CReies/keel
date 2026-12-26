import { useEffect, useRef, useState } from "react";
import { useGoals, useLoans } from "../api/queries.ts";
import { isDone } from "../goals/model.ts";
import { useStill } from "../shared/store.ts";

const colors = ["var(--accent)", "var(--income)", "var(--spend)", "var(--hue-4)"];

/** A first snapshot sets the baseline, even when it already contains completed plans. */
export function Celebration() {
  const goals = useGoals().data?.goals;
  const loans = useLoans().data;
  const still = useStill();
  const previous = useRef({ saving: new Set<string>(), owing: new Set<string>() });
  const [burst, setBurst] = useState(0);

  useEffect(() => {
    const before = previous.current;
    previous.current = {
      saving: new Set(goals?.filter((g) => !isDone(g)).map((g) => g.id)),
      owing: new Set(loans?.filter((l) => l.owed > 0).map((l) => l.id)),
    };
    if (still) {
      setBurst(0);
      return;
    }
    const reached = goals?.some((g) => isDone(g) && before.saving.has(g.id));
    const paid = loans?.some((l) => l.owed <= 0 && before.owing.has(l.id));
    if (reached || paid) setBurst((n) => n + 1);
  }, [goals, loans, still]);

  return !still && burst > 0 ? <Confetti key={burst} setBurst={setBurst} /> : null;
}

function Confetti({ setBurst }: { setBurst: (value: number) => void }) {
  const layer = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const box = layer.current!;
    const pace = Number(getComputedStyle(box).getPropertyValue("--pace")) || 1;
    const pieces = Array.from({ length: 48 }, (_, i) => {
      const piece = document.createElement("span");
      const side = i % 2 ? 1 : -1;
      const distance = side * (10 + Math.random() * 45);
      const height = 18 + Math.random() * 32;
      piece.style.cssText = `position:absolute;top:58%;left:${side > 0 ? 4 : 96}%;width:7px;height:11px;background:${colors[i % colors.length]}`;
      box.append(piece);
      return piece.animate(
        [
          { transform: "translate(0, 0) rotate(0deg)", easing: "ease-out" },
          { transform: `translate(${distance * 0.65}vw, -${height}vh) rotate(240deg)`, offset: 0.4 },
          { transform: `translate(${distance}vw, 35vh) rotate(720deg)`, opacity: 0 },
        ],
        { duration: (1200 + Math.random() * 500) * pace, fill: "forwards" },
      );
    });
    void Promise.all(pieces.map((flight) => flight.finished)).then(() => setBurst(0), () => {});
    return () => {
      for (const flight of pieces) flight.cancel();
      box.replaceChildren();
    };
  }, [setBurst]);

  return <div ref={layer} aria-hidden="true" style={{ position: "fixed", inset: 0, zIndex: 10, pointerEvents: "none" }} />;
}
