import { useQuery } from "@tanstack/react-query";
import type { Currency } from "../../../api/types/shared/Currency";
import type { RegionView } from "../../../api/types/region/RegionView";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { sortCurrencies } from "../../../shared/lib/money/currencies.ts";
import { setRegion } from "../../../shared/lib/region.ts";
import { readOptions, readRegion, saveRegion } from "../services/region.ts";

/** Each person who uses this browser keeps theirs here, to write every amount well since the page opens. */
const keyOf = (id: string) => `keel-region-${id}`;
let own: string | undefined;
let known = false;

function take(id: string) {
  try {
    const kept = JSON.parse(localStorage.getItem(keyOf(id)) ?? "null") as RegionView | null;
    if (!kept) return;
    known = true;
    setRegion(kept);
  } catch {
    // It is asked for again.
  }
}

/** The one of who is in, as this browser remembers it. */
export function openRegion(id: string) {
  own = id;
  take(id);
}

function settle(v: RegionView) {
  known = true;
  if (own) localStorage.setItem(keyOf(own), JSON.stringify(v));
  setRegion(v);
  return v;
}

/** Another tab of the same person. */
addEventListener("storage", (e) => own && e.key === keyOf(own) && take(own));

export const regionQuery = () => saved(["region"], () => readRegion().then(settle));

/** Asks for it and tells whether it can already be painted: only the first time in a browser it has to wait. */
export function useRegionReady() {
  const { isPending } = useQuery(regionQuery());
  return known || !isPending;
}

export const useSaveRegion = () => useWrite((r: Parameters<typeof saveRegion>[0]) => saveRegion(r).then(settle));
export const useRegionOptions = (enabled = true) => useQuery({ ...saved(["region-options"], readOptions), staleTime: Infinity, enabled });

/** All those an account can be in. Until they are known, the usual ones. */
export function useCurrencies(chosen: Currency): Currency[] {
  const { data } = useRegionOptions();
  return sortCurrencies([chosen, "USD", "EUR", ...(data?.currencies ?? [])]);
}
