import { useId, type PointerEvent, type ReactNode } from "react";
import { useStyle } from "../../appearance/facades/look.ts";
import { useAmountVisibility } from "../../../shared/lib/money/amounts.ts";
import { compact } from "../../../shared/lib/money/money.ts";
import { heightOf, type Scale } from "../model/series.ts";

/**
 * The frame of a chart: axis, grid and the position being read. It is chosen by moving over it, touching it
 * or with the arrow keys, and whoever draws it writes that position below, in full.
 */
export function Plot(p: {
  scale: Scale;
  /** How many positions there are across. */
  count: number;
  index: number;
  onIndex: (i: number) => void;
  /** Bars take a slot each; a line goes from edge to edge. */
  slots?: boolean;
  label: string;
  /** What the chosen position says, for whoever does not see it. */
  text: string;
  start: string;
  end: string;
  children: ReactNode;
}) {
  const hidden = useAmountVisibility() === "hidden";
  function choose(e: PointerEvent<HTMLDivElement>) {
    const box = e.currentTarget.getBoundingClientRect();
    const at = (e.clientX - box.left) / box.width;
    const i = p.slots ? Math.floor(at * p.count) : Math.round(at * (p.count - 1));
    p.onIndex(Math.min(p.count - 1, Math.max(0, i)));
  }
  return (
    <div className="plot">
      <div className="plot-axis" aria-hidden="true">
        {p.scale.ticks.map((t) => (
          <span key={t} style={{ top: `${heightOf(t, p.scale)}%` }}>
            {hidden ? "•••" : compact(t)}
          </span>
        ))}
      </div>
      <div className="plot-area" onPointerDown={choose} onPointerMove={(e) => (e.pointerType === "mouse" || e.buttons > 0) && choose(e)}>
        {p.scale.ticks.map((t) => (
          <span key={t} className={t === 0 ? "grid zero" : "grid"} style={{ top: `${heightOf(t, p.scale)}%` }} />
        ))}
        {p.children}
        <input
          type="range"
          className="plot-keys"
          min={0}
          max={p.count - 1}
          value={p.index}
          aria-label={p.label}
          aria-valuetext={p.text}
          onChange={(e) => p.onIndex(Number(e.target.value))}
        />
      </div>
      <div className="plot-ends muted" aria-hidden="true">
        <span>{p.start}</span>
        <span>{p.end}</span>
      </div>
    </div>
  );
}

const across = (i: number, count: number) => (count > 1 ? (i / (count - 1)) * 100 : 0);

/** A line that ends where its values end, even if another one goes further. */
export function Line({ values, count, scale, className }: { values: number[]; count: number; scale: Scale; className: string }) {
  const id = useId();
  // What came before is only a line: it is what the other one is compared with.
  const filled = useStyle().chart.kind === "glass" && className !== "before" && values.length > 1;
  const d = values.map((v, i) => `${i ? "L" : "M"}${across(i, count).toFixed(2)} ${heightOf(v, scale).toFixed(2)}`).join("");
  return (
    <svg className={`plot-line ${className}`} viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
      {filled && (
        <>
          <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stopColor="var(--mark)" stopOpacity="0.42" />
            <stop offset="1" stopColor="var(--mark)" stopOpacity="0" />
          </linearGradient>
          <path className="area" d={`${d}L${across(values.length - 1, count).toFixed(2)} 100L0 100Z`} style={{ fill: `url(#${id})` }} />
        </>
      )}
      <path d={d} vectorEffect="non-scaling-stroke" />
    </svg>
  );
}

export const Cross = ({ index, count }: { index: number; count: number }) => <span className="cross" style={{ left: `${across(index, count)}%` }} />;

export function Dot({ value, index, count, scale, className }: { value: number | undefined; index: number; count: number; scale: Scale; className: string }) {
  if (value === undefined) return null;
  return <span className={`dot ${className}`} style={{ left: `${across(index, count)}%`, top: `${heightOf(value, scale)}%` }} />;
}

export const Key = ({ className, children }: { className: string; children: ReactNode }) => (
  <span className={`key ${className}`}>{children}</span>
);
