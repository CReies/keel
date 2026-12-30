import { useMutation } from "@tanstack/react-query";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { today } from "../../../shared/lib/dates.ts";
import { download, downloadBefore, restore } from "../services/copies.ts";

/** Everything of this browser in one file, like the copies of a server. */
export const useDownload = () => useMutation({ mutationFn: () => download(`keel-${today()}.db`) });
export const useDownloadBefore = () => useMutation({ mutationFn: () => downloadBefore(`keel-before-${today()}.db`) });
export const useRestore = () => useWrite(restore);
