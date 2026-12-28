import { useMutation, useQuery } from "@tanstack/react-query";
import { useWrite } from "../../../infrastructure/query/write.ts";
import * as api from "../services/plugins.ts";

export const usePlugins = () => useQuery({ queryKey: ["plugins"], queryFn: api.listPlugins });

/** It is asked for outside of this Keel: only when someone looks at it. */
export const useOffers = (wanted = true) => useQuery({ queryKey: ["plugins", "offers"], queryFn: api.listOffers, enabled: wanted, retry: false });

export const useInstallOffer = () => useWrite(api.installOffer);
/** One after another. If one fails, those before it stay. */
export const useInstallOffers = () =>
  useWrite(async (offers: { id: string; sites: string[] }[]) => {
    for (const offer of offers) await api.installOffer(offer);
  });
export const usePreviewFile = () => useMutation({ mutationFn: api.previewFile });
export const useInstallFile = () => useWrite(api.installFile);
export const useSavePluginKey = (id: string) => useWrite((key: string) => api.savePluginKey(id, key));
export const useRemovePlugin = () => useWrite(api.removePlugin);
