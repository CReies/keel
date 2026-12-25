import type { CSSProperties } from "react";
import { MiniAdornments } from "../adornments/lazy.tsx";
import { adornmentVariables, marksOf, variablesOf } from "../shared/look.ts";
import type { Colors, Mode, SceneId, Theme } from "../shared/themes.ts";

const BARS = [38, 64, 46, 82, 58, 100];

/** A little of everything a theme changes, with made-up amounts. */
export function MiniScreen({ theme, colors, mode, scene }: { theme: Theme; colors: Colors; mode: Mode; scene: SceneId | undefined }) {
  return (
    <span className="mini" {...marksOf(theme)} style={{ ...variablesOf(theme, colors), ...(scene && adornmentVariables(theme, colors)), colorScheme: mode } as CSSProperties} aria-hidden="true">
      {scene && <MiniAdornments scene={scene} />}
      <span className="mini-label">Tengo</span>
      <span className="mini-figure">$ 2.480.000</span>
      <span className="mini-card">
        <span className="mini-bars">
          {BARS.map((h, i) => (
            <i key={h} className={i % 2 ? "spend" : "income"} style={{ "--tall": `${h}%` } as CSSProperties} />
          ))}
        </span>
        <svg viewBox="0 0 100 24" preserveAspectRatio="none">
          <path d="M0 20 18 15 36 17 55 9 76 11 100 3" vectorEffect="non-scaling-stroke" />
        </svg>
        <span className="track">
          <span style={{ "--part": "62%" } as CSSProperties} />
        </span>
      </span>
      <span className="mini-button">Registrar</span>
    </span>
  );
}
