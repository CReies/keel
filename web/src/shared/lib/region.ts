import { useSyncExternalStore } from "react";
import type { Currency } from "../../api/types/shared/Currency";
import type { RegionView } from "../../api/types/region/RegionView";
import { tr } from "../language/tr.ts";

/** Where everyone was before there was a choice. */
export const COLOMBIA: RegionView = {
  chosen: false,
  region: { country: "CO", currency: "COP", zone: "America/Bogota", numbers: "comma", tax: { name: "4x1000", percent: "0.4" } },
  tax_currency: "COP",
};

/** The one of who is in. What writes amounts and dates reads it from here, also outside the components. */
let current = COLOMBIA;
const listeners = new Set<() => void>();

export function setRegion(next: RegionView) {
  if (JSON.stringify(next) === JSON.stringify(current)) return;
  current = next;
  listeners.forEach((f) => f());
}

export const useRegion = () =>
  useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => void listeners.delete(f);
    },
    () => current,
  );

export const region = () => current.region;
export const mainCurrency = () => current.region.currency;

const SEPARATORS = { comma: [".", ","], point: [",", "."], space: ["\u00a0", ","] } as const;
/** What groups the thousands and what comes before the decimals. */
export const separators = () => SEPARATORS[current.region.numbers];

/** What the banks charge on each transaction, as this person calls it. */
export const taxName = () => current.region.tax?.name ?? tr("impuesto");
export const isTaxed = (currency: Currency | undefined) => current.region.tax !== null && currency === current.tax_currency;
