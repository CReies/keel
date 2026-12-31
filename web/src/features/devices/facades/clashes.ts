import { useQuery } from "@tanstack/react-query";
import { useWrite } from "../../../infrastructure/query/write.ts";
import type { Refused } from "../model/clashes.ts";
import { applyClash, discardClash, listClashes } from "../services/clashes.ts";

export const useClashes = () => useQuery({ queryKey: ["clashes"], queryFn: listClashes }).data ?? [];
/** Whether what was written stays, over what there is now. */
export const useChoose = (r: Refused) => useWrite((mine: boolean) => (mine ? applyClash(r) : discardClash(r)));
