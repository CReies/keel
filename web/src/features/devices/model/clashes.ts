import type { ErrorCode } from "../../../api/types/shared/ErrorCode";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { TransactionInput } from "../../../api/types/transactions/TransactionInput";
import { tr } from "../../../shared/language/tr.ts";

/** Something that was written on a device, and could not be done after what another one did. */
export interface Refused {
  device: string;
  number: number;
  /** In milliseconds. */
  at: number;
  method: string;
  path: string;
  /** What it carried, unless it was a file. */
  data: Record<string, unknown> | null;
  why: ErrorCode | null;
}

/** With how the transaction is now, if it was about one that is still there. */
export type Clash = Refused & { now?: Transaction };

const parts = (path: string) => path.replace(/^\/api\//, "").split(/[/?]/);
export const areaOf = (r: Refused) => parts(r.path)[0]!;

/** The transaction that it wanted to change or delete. */
export const transactionOf = (r: Refused) => (/^\/api\/transactions\/(?!batch|restore)[^/?]+(\?|$)/.test(r.path) ? parts(r.path)[1] : undefined);

/** The transaction as it was written there. */
export const written = (r: Refused) =>
  r.data && r.method !== "DELETE" && (r.path === "/api/transactions" || transactionOf(r)) ? (r.data as unknown as TransactionInput) : undefined;

const NAMES: Record<string, string> = {
  accounts: tr("Cuenta"),
  assets: tr("Inversión"),
  budgets: tr("Presupuesto"),
  cards: tr("Tarjeta"),
  categories: tr("Categoría"),
  cdts: tr("CDT"),
  goals: tr("Objetivo"),
  imports: tr("Importación"),
  loans: tr("Préstamo"),
  schedules: tr("Pago programado"),
  transactions: tr("Movimiento"),
};
const ACTIONS: Record<string, string> = { POST: tr("Agregar"), PUT: tr("Cambiar"), DELETE: tr("Eliminar") };

export const areaName = (r: Refused) => NAMES[areaOf(r)] ?? tr("Ajustes");
export const actionName = (r: Refused) => ACTIONS[r.method] ?? "";
/** How the person calls it. */
export const ownName = (r: Clash) => [r.data?.name, r.data?.description, r.now?.description].find((n): n is string => typeof n === "string" && n !== "");

const isOld = (r: Refused) => Boolean(r.why?.code.endsWith("_changed"));

/** Where to read the version that each thing has now. */
const VERSIONED = ["accounts", "cards", "goals", "loans", "schedules", "transactions"];

/** A file is not kept in a way that can be sent again, and what is old needs the version of now. */
export const canApply = (r: Refused) => (r.data !== null || r.method === "DELETE") && (!isOld(r) || VERSIONED.includes(areaOf(r)));

export type Versions = (area: string, id: string) => Promise<number | undefined>;

/** The same request, over what there is now. */
export async function renewed(r: Refused, versionOf: Versions): Promise<{ path: string; data: Record<string, unknown> | undefined }> {
  const path = r.path.replace(/^\/api/, "");
  const data = r.data ?? undefined;
  if (!isOld(r)) return { path, data };
  const area = areaOf(r);
  if (Array.isArray(data?.transactions)) {
    const refs = data.transactions as { id: string; version: number }[];
    const now = await Promise.all(refs.map(async ({ id }) => ({ id, version: await versionOf(area, id) })));
    return { path, data: { ...data, transactions: now.filter((t) => t.version !== undefined) } };
  }
  const version = await versionOf(area, parts(r.path)[1]!);
  if (version === undefined) return { path, data };
  return { path: path.replace(/([?&]version=)\d+/, `$1${version}`), data: data && "version" in data ? { ...data, version } : data };
}
