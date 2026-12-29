import { Fragment, type ReactNode } from "react";
import { pieces } from "./fill.ts";
import { tr } from "./tr.ts";

/** A sentence with something more than text inside: `rich("Debes {amount}.", { amount: <Amount … /> })`. */
export const rich = (text: string, values: Record<string, ReactNode>): ReactNode =>
  // The place in the sentence is what tells the pieces apart: they never move.
  pieces(tr(text)).map((piece, i) => <Fragment key={i}>{i % 2 ? values[piece] : piece}</Fragment>);
