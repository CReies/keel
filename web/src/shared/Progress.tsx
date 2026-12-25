import type { CSSProperties } from "react";

/** How far along something is. Only a picture: the figures are always written next to it. */
export const Progress = ({ value, of, over = false }: { value: number; of: number; over?: boolean }) => (
  <span className={over ? "track over" : "track"} aria-hidden="true">
    <span style={{ "--part": `${of > 0 ? Math.min(100, Math.max(0, (value / of) * 100)) : 0}%` } as CSSProperties} />
  </span>
);
