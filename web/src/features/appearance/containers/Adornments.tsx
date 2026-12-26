import { useEffect, useId, useRef, type CSSProperties, type ReactNode } from "react";
import { useLook } from "../facades/look.ts";
import { adornmentColors, paletteOf, worn } from "../model/look.ts";
import { useShownMode } from "../facades/preferences.ts";
import type { SceneId } from "../../../shared/themes.ts";
import { DRAWINGS, SHAPES, type Art, type Falls, type Piece, type Wave } from "../model/drawings.ts";
import { countOf, flakeAt, seedsOf } from "../model/falls.ts";

/** How far each shape gets from its center. */
const REACH: Record<string, number> = { dot: 1.2, bat: 20 };
const FRAME = 1000 / 30;
/** The fireworks are only for whoever has just opened Keel. */
const GREETING = 5_000;
/** Large and soft: where, how big, and when each one starts. */
const BURSTS = [[0.24, 0.2, 90, 0.3], [0.78, 0.34, 120, 0.9], [0.4, 0.52, 100, 1.5], [0.85, 0.7, 80, 2.1], [0.18, 0.76, 110, 2.6]] as const;
if (performance.now() < GREETING) {
  document.documentElement.dataset.greeting = "";
  setTimeout(() => delete document.documentElement.dataset.greeting, GREETING);
}

/** Each shape is painted once: moving a picture costs much less than drawing it. */
function pictureOf(shape: string, falls: Falls, color: string, paper: string, density: number) {
  const reach = Math.ceil((REACH[shape] ?? 18) * falls.size[shape]![1] * density);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = reach * 2;
  const c = canvas.getContext("2d")!;
  c.translate(reach, reach);
  c.scale(falls.size[shape]![1] * density, falls.size[shape]![1] * density);
  c.lineCap = c.lineJoin = "round";
  for (const p of SHAPES[shape]!) {
    const path = new Path2D(p.d);
    const paint = p.paint === "paper" ? paper : color;
    if (p.stroke) {
      c.strokeStyle = paint;
      c.lineWidth = p.stroke;
      c.stroke(path);
    } else {
      c.fillStyle = paint;
      c.fill(path);
    }
  }
  return canvas;
}

export function Falling({ scene }: { scene: SceneId }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const { theme, colors } = worn(useLook());
  const mode = useShownMode();
  const { paper } = paletteOf(theme, colors, mode);
  const { flake0, flake1 } = adornmentColors(theme, colors, mode);
  useEffect(() => {
    const canvas = ref.current!;
    const c = canvas.getContext("2d")!;
    const { falls } = DRAWINGS[scene];
    // More dots than this are not told apart in something so soft.
    const density = Math.min(devicePixelRatio, 2);
    const pictures = [flake0!, flake1!].map((color) => Object.fromEntries([...new Set(falls.shapes)].map((s) => [s, pictureOf(s, falls, color, paper, density)])));
    let [width, height] = [0, 0];
    let seeds: number[][] = [];
    const measure = () => {
      [width, height] = [canvas.clientWidth, canvas.clientHeight];
      [canvas.width, canvas.height] = [width * density, height * density];
      seeds = seedsOf(countOf(falls, width, height));
    };
    let seconds = 0;
    let last = 0;
    let asked = 0;
    const greets = scene === "fireworks" && document.documentElement.dataset.greeting !== undefined;
    const greet = () => {
      c.setTransform(density, 0, 0, density, 0, 0);
      c.lineWidth = 3;
      c.lineCap = "round";
      BURSTS.forEach(([x, y, size, start], i) => {
        const part = (seconds - start) / 1.8;
        if (part <= 0 || part >= 1) return;
        const far = size * (1 - (1 - part) ** 3);
        c.globalAlpha = 1 - part ** 3;
        c.strokeStyle = [flake0!, flake1!][i % 2]!;
        c.beginPath();
        for (let k = 0; k < 16; k++) {
          const [cos, sin] = [Math.cos((k * Math.PI) / 8), Math.sin((k * Math.PI) / 8)];
          c.moveTo(x * width + cos * far * 0.5, y * height + sin * far * 0.5);
          c.lineTo(x * width + cos * far, y * height + sin * far);
        }
        c.stroke();
      });
      c.globalAlpha = 1;
    };
    const draw = () => {
      c.setTransform(1, 0, 0, 1, 0, 0);
      c.clearRect(0, 0, canvas.width, canvas.height);
      if (greets && seconds < GREETING / 1000) greet();
      seeds.forEach((s, i) => {
        const f = flakeAt(falls, i, s, seconds, width, height);
        const picture = pictures[f.tone]![f.shape]!;
        const size = (f.scale / falls.size[f.shape]![1]) * picture.width;
        const [cos, sin] = [Math.cos((f.turn * Math.PI) / 180), Math.sin((f.turn * Math.PI) / 180)];
        c.setTransform(cos, sin, -sin, cos, f.x * density, f.y * density);
        c.drawImage(picture, -size / 2, -size / 2, size, size);
      });
    };
    const step = (now: number) => {
      asked = requestAnimationFrame(step);
      if (now - last < FRAME - 2) return;
      // After being out of sight, it goes on from where it was.
      seconds += Math.min(now - last, 100) / 1000;
      last = now;
      draw();
    };
    const watch = new ResizeObserver(() => {
      measure();
      draw();
    });
    watch.observe(canvas);
    const visible = () => {
      cancelAnimationFrame(asked);
      if (!document.hidden) asked = requestAnimationFrame(step);
    };
    document.addEventListener("visibilitychange", visible);
    visible();
    return () => {
      cancelAnimationFrame(asked);
      watch.disconnect();
      document.removeEventListener("visibilitychange", visible);
    };
  }, [scene, flake0, flake1, paper]);
  return <canvas ref={ref} className="falling" aria-hidden="true" />;
}

const paintOf = (p: Piece) => `var(--${p.paint})`;

function Pieces({ pieces }: { pieces: Piece[] }) {
  const id = useId();
  return (
    <>
      {pieces.some((p) => p.fades) && (
        <radialGradient id={id}>
          <stop stopColor="var(--flame)" />
          <stop offset="1" stopColor="var(--flame)" stopOpacity="0" />
        </radialGradient>
      )}
      {pieces.map((p, i) => {
        const shape = <path key={i} d={p.d} opacity={p.alpha} {...(p.stroke ? { fill: "none", stroke: paintOf(p), strokeWidth: p.stroke, strokeLinecap: "round" } : { fill: p.fades ? `url(#${id})` : paintOf(p) })} />;
        const m = p.move;
        return m ? (
          <g key={i} className={`moves ${m.kind}`} style={{ transformOrigin: `${m.x}px ${m.y}px`, "--phase": m.phase } as CSSProperties}>
            {shape}
          </g>
        ) : (
          shape
        );
      })}
    </>
  );
}

const TALL = 64;
const Drawn = ({ art, className, height = TALL }: { art: Art; className?: string; height?: number }) => (
  <svg className={className} width={art.width} height={height} viewBox={`0 0 ${art.width} ${height}`}>
    <Pieces pieces={art.pieces} />
  </svg>
);

const LONG = 70;
/** One after the other, wider than any screen: they move the width of one and start again. */
const Waves = ({ list }: { list: Wave[] }) =>
  list.map((w, i) => (
    <svg key={i} className="moves waves" width={LONG * 60} height={TALL} style={{ left: -w.phase - 60, "--time": `${60 / w.speed}s` } as CSSProperties}>
      <path d={`M0 ${w.y}${"q15-12 30 0t30 0".repeat(LONG)}V${TALL}H0Z`} fill={`var(--${w.paint})`} />
    </svg>
  ));

const Strip = ({ className, last, children }: { className: string; last?: string | undefined; children: ReactNode }) => (
  <div className={className} style={last ? ({ "--last": `var(--${last})` } as CSSProperties) : undefined} aria-hidden="true">
    {children}
  </div>
);

export function Ends({ scene }: { scene: SceneId }) {
  const { edge, floor, ground } = DRAWINGS[scene];
  return (
    <>
      {edge && (
        <Strip className="adornment edge">
          {Array.from({ length: Math.ceil(Math.max(screen.width, innerWidth) / edge.width) }, (_, i) => (
            <Drawn key={i} art={edge} height={28} />
          ))}
        </Strip>
      )}
      {floor && (
        <Strip className="adornment floor" last={floor.layers.at(-1)!.paint}>
          {floor.kind === "waves" ? (
            <Waves list={floor.layers} />
          ) : (
            <svg width="100%" height={TALL} viewBox={`0 0 390 ${TALL}`} preserveAspectRatio="none">
              <Pieces pieces={floor.layers} />
            </svg>
          )}
        </Strip>
      )}
      {ground && (
        <Strip className="adornment ground" last={ground.waves?.at(-1)!.paint}>
          {ground.waves && <Waves list={ground.waves} />}
          {(["left", "middle", "right"] as const).map((k) => ground[k] && <Drawn key={k} className={k} art={ground[k]} />)}
        </Strip>
      )}
    </>
  );
}

const CORNER = [96, 60] as const;
export const CornerArt = ({ scene }: { scene: SceneId }) => (
  <svg className="corner" width={CORNER[0]} height={CORNER[1]} viewBox={`0 0 ${CORNER.join(" ")}`} aria-hidden="true">
    <Pieces pieces={DRAWINGS[scene].corner ?? []} />
  </svg>
);

const MINI = seedsOf(9);
/** Without moving: a few of those that fall, and what goes next to the figure. */
export function Mini({ scene }: { scene: SceneId }) {
  const { falls, corner, edge } = DRAWINGS[scene];
  return (
    <svg className="mini-adornments" viewBox="0 0 160 200" preserveAspectRatio="xMaxYMin slice">
      {MINI.map((seeds, i) => {
        const f = flakeAt(falls, i, seeds, 0, 150, 190);
        return (
          <g key={i} transform={`translate(${f.x.toFixed(1)} ${f.y.toFixed(1)}) rotate(${f.turn.toFixed(0)}) scale(${(f.scale * 0.7).toFixed(2)})`}>
            {SHAPES[f.shape]!.map((p, k) => (
              <path key={k} d={p.d} {...(p.stroke ? { fill: "none", stroke: p.paint === "own" ? `var(--flake${f.tone})` : paintOf(p), strokeWidth: p.stroke } : { fill: `var(--flake${f.tone})` })} />
            ))}
          </g>
        );
      })}
      {corner && (
        <g transform="translate(106 8) scale(.52)">
          <Pieces pieces={corner} />
        </g>
      )}
      {edge && (
        <g transform="scale(.62)">
          <Pieces pieces={edge.pieces} />
        </g>
      )}
    </svg>
  );
}
