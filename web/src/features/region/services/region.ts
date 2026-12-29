import type { Region } from "../../../api/types/region/Region";
import type { RegionOptions } from "../../../api/types/region/RegionOptions";
import type { RegionView } from "../../../api/types/region/RegionView";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readRegion = () => read<RegionView>("/region");
export const saveRegion = (r: Region) => request<RegionView>("PUT", "/region", r);
/** With what fits this device: its clock and its language. */
export const readOptions = () => {
  const { timeZone: zone, locale } = Intl.DateTimeFormat().resolvedOptions();
  return read<RegionOptions>(`/region/options?${new URLSearchParams({ zone, language: navigator.language || locale })}`);
};
