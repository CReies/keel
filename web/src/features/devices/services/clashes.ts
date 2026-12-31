import type { ScheduleDetail } from "../../../api/types/schedules/ScheduleDetail";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { read, request } from "../../../infrastructure/http/client.ts";
import { forgetRefused, refusedChanges } from "../../../infrastructure/local/keel.ts";
import { ApiError } from "../../../shared/lib/errors.ts";
import { type Clash, type Refused, renewed, transactionOf } from "../model/clashes.ts";

/** Undefined if it is not there any more. */
async function find<T>(path: string): Promise<T | undefined> {
  try {
    return await read<T>(path);
  } catch (e) {
    if (e instanceof ApiError && e.code.endsWith("_not_found")) return undefined;
    throw e;
  }
}

export async function listClashes(): Promise<Clash[]> {
  const all = JSON.parse(await refusedChanges()) as Refused[];
  return Promise.all(
    all.map(async (r) => {
      const id = transactionOf(r);
      const now = id && (await find<Transaction>(`/transactions/${id}`));
      return now ? { ...r, now } : r;
    }),
  );
}

async function versionOf(area: string, id: string) {
  if (area === "transactions") return (await find<Transaction>(`/transactions/${id}`))?.version;
  if (area === "schedules") return (await find<ScheduleDetail>(`/schedules/${id}`))?.schedule.version;
  // A card has the version of its account.
  const all = await read<{ id: string; version: number }[]>(area === "cards" ? "/accounts" : `/${area}`);
  return all.find((x) => x.id === id)?.version;
}

export const discardClash = (r: Refused) => forgetRefused(r.device, r.number);

/** If it cannot be done now either, it keeps waiting. */
export async function applyClash(r: Refused) {
  const { path, data } = await renewed(r, versionOf);
  await request(r.method, path, data);
  await discardClash(r);
}
