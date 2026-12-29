import type { CdtEdit } from "../../../api/types/investments/CdtEdit";
import type { CdtReceipt } from "../../../api/types/investments/CdtReceipt";
import type { CdtRenewal } from "../../../api/types/investments/CdtRenewal";
import type { CdtView } from "../../../api/types/investments/CdtView";
import type { NewCdt } from "../../../api/types/investments/NewCdt";
import { request } from "../../../infrastructure/http/client.ts";

export const createCdt = (d: NewCdt) => request<CdtView>("POST", "/cdts", d);
export const changeCdt = (id: string, d: CdtEdit) => request<CdtView>("PUT", `/cdts/${id}`, d);
export const renewCdt = (id: string, d: CdtRenewal) => request<CdtView>("POST", `/cdts/${id}/renewal`, d);
export const deleteCdt = (c: CdtView) => request<null>("DELETE", `/cdts/${c.id}?version=${c.version}`);

/** With the date of an interest payment, that one. Without it, the end of the CDT. */
const receiptPath = (id: string, date?: string) => (date ? `/cdts/${id}/payments/${date}` : `/cdts/${id}/closing`);
export const saveReceipt = (id: string, r: CdtReceipt, date?: string) => request<CdtView>("PUT", receiptPath(id, date), r);
export const deleteReceipt = (id: string, date?: string) => request<CdtView>("DELETE", receiptPath(id, date));
