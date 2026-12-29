import type { CdtEdit } from "../../../api/types/investments/CdtEdit";
import type { CdtReceipt } from "../../../api/types/investments/CdtReceipt";
import type { CdtRenewal } from "../../../api/types/investments/CdtRenewal";
import type { CdtView } from "../../../api/types/investments/CdtView";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { changeCdt, createCdt, deleteCdt, deleteReceipt, renewCdt, saveReceipt } from "../services/cdts.ts";

export const useCreateCdt = () => useWrite(createCdt);
export const useChangeCdt = (id: string) => useWrite((d: CdtEdit) => changeCdt(id, d));
export const useRenewCdt = (id: string) => useWrite((d: CdtRenewal) => renewCdt(id, d));
export const useDeleteCdt = (c: CdtView) => useWrite(() => deleteCdt(c));
/** With the date of an interest payment, that one. Without it, the end of the CDT. */
export const useSaveReceipt = (id: string, date?: string) => useWrite((r: CdtReceipt) => saveReceipt(id, r, date));
export const useDeleteReceipt = (id: string, date?: string) => useWrite(() => deleteReceipt(id, date));
