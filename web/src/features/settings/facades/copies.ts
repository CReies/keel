import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { today } from "../../../shared/lib/dates.ts";
export { useDevices } from "../../../infrastructure/local/devices.ts";
import { askToKeep, download, downloadBefore, isKept, restore } from "../services/copies.ts";

/** Everything of this browser in one file, like the copies of a server. */
export const useDownload = () => useMutation({ mutationFn: () => download(`keel-${today()}.db`) });
export const useDownloadBefore = () => useMutation({ mutationFn: () => downloadBefore(`keel-before-${today()}.db`) });
export const useRestore = () => useWrite(restore);

const KEPT = ["kept"];
/** Whether the browser promised not to delete the data by itself. */
export const useKept = () => useQuery({ queryKey: KEPT, queryFn: isKept }).data;
export function useAskToKeep() {
  const client = useQueryClient();
  return useMutation({ mutationFn: askToKeep, onSuccess: (kept) => client.setQueryData(KEPT, kept) });
}
