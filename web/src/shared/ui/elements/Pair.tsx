import type { ReactNode } from "react";

/** A name and its value, inside a `dl`. */
export const Pair = ({ name, children }: { name: ReactNode; children: ReactNode }) => (
  <div>
    <dt>{name}</dt>
    <dd>{children}</dd>
  </div>
);
