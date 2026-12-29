import { useEffect, useRef } from "react";
import { useStill } from "../../../shared/lib/device/media.ts";
import { useEffects, useShownMode } from "../../appearance/facades/preferences.ts";
import { useOwnPicture } from "../facades/friends.ts";
import { HEIGHT, WIDTH } from "../model/companions.ts";
import { cellOf, type Friend } from "../model/friends.ts";
import { strollAt } from "../model/stroll.ts";
import { WIDE } from "../model/world.ts";

/** Between two pictures, in milliseconds. */
const OFTEN = 40;

/** One that is not here yet, coming and going. Without animations it only sits. */
export function Stroll({ friend }: { friend: Friend }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const picture = useOwnPicture(friend, useShownMode());
  const still = useStill();
  const quiet = useEffects() === "off" || still;
  useEffect(() => {
    const c = canvas.current!;
    const image = new Image();
    const start = performance.now();
    function draw() {
      const width = c.parentElement!.clientWidth;
      const { x, direction, frame } = quiet ? ({ x: width / 2, direction: 1, frame: "sit0" } as const) : strollAt((performance.now() - start) / 1000, width);
      const { column } = cellOf(frame, friend);
      const context = c.getContext("2d")!;
      context.clearRect(0, 0, WIDTH, HEIGHT);
      context.drawImage(image, column * WIDTH, 0, WIDTH, HEIGHT, 0, 0, WIDTH, HEIGHT);
      c.style.transform = `translateX(${Math.round(x - WIDE / 2)}px) scaleX(${direction})`;
    }
    let timer: ReturnType<typeof setInterval> | undefined;
    image.onload = () => {
      draw();
      if (!quiet) timer = setInterval(draw, OFTEN);
    };
    image.src = picture ?? "";
    return () => {
      image.onload = null;
      clearInterval(timer);
    };
  }, [friend, picture, quiet]);
  return (
    <div className="companion-stroll" aria-hidden="true">
      <canvas ref={canvas} width={WIDTH} height={HEIGHT} />
    </div>
  );
}
