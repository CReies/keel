import type { Ref } from "react";

/** Where it is taken to be put away. It is seen while it is held, and opens when it is near. */
export const Door = ({ ref }: { ref: Ref<SVGSVGElement> }) => (
  <svg ref={ref} className="companion-door" viewBox="0 0 64 64" aria-hidden="true">
    <path className="frame" d="M6 62V31a26 26 0 0 1 52 0v31z" />
    <path className="inside" d="M12 62V31a20 20 0 0 1 40 0v31z" />
    <g className="leaf">
      <path d="M12 62V31a20 20 0 0 1 40 0v31z" />
      <circle cx="45" cy="42" r="2.6" />
    </g>
  </svg>
);
