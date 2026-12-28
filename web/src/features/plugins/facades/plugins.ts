import { useMutation, useQuery } from "@tanstack/react-query";
import { useWrite } from "../../../infrastructure/query/write.ts";
import * as api from "../services/plugins.ts";

export const usePlugins = () => useQuery({ queryKey: ["plugins"], queryFn: api.listPlugins });

/** It is asked for outside of this Keel: only when someone looks at it. */
export const useOffers = (wanted = true) => useQuery({ queryKey: ["plugins", "offers"], queryFn: api.listOffers, enabled: wanted, retry: false });

export const useInstallOffer = () => useWrite(api.installOffer);
/** One after another. If one fails, those before it stay. */
export const useInstallOffers = () =>
  useWrite(async (ids: string[]) => {
    for (const id of ids) await api.installOffer(id);
  });
export const usePreviewFile = () => useMutation({ mutationFn: api.previewFile });
export const useInstallFile = () => useWrite(api.installFile);
export const useRemovePlugin = () => useWrite(api.removePlugin);
