import { createContext, use, type CSSProperties, type ReactNode } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import { format } from "../../lib/money/money.ts";
import { Amount } from "./Amount.tsx";

/** What goes next to the leading figure of a page, if anything. */
export const Beside = createContext<ReactNode>(null);

/** Leading figure. Fits the width according to its length. */
export function BigFigure({ value, currency, className }: { value: number; currency: Currency; className: string }) {
  const beside = use(Beside);
  return (
    <p className={`big-figure ${className}`} style={{ "--length": format(value, currency).length } as CSSProperties}>
      <Amount value={value} currency={currency} />
      {className === "grand-total" && beside}
    </p>
  );
}
