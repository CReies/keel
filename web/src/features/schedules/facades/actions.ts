import type { Resolution } from "../../../api/types/Resolution";
import type { Schedule } from "../../../api/types/Schedule";
import type { ScheduleStatus } from "../../../api/types/ScheduleStatus";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { answer, reopen, setStatus } from "../services/schedules.ts";

const DONE: Record<Resolution["action"], string> = { record: "registrado", link: "enlazado", skip: "omitido" };

/**
 * Answers a date, with a way back while it only affects that date. Its row disappears as soon as it
 * is answered: the notices hang from the promise, which outlives it, and not from the callbacks.
 */
export function useResolve(s: Schedule, date: string) {
  const back = useWrite(() => reopen(s.id, date));
  const resolve = useWrite((r: Resolution) => answer(s.id, date, r));
  return {
    pending: resolve.isPending || back.isPending,
    error: resolve.error,
    reopen: () => void back.mutateAsync(undefined).then(() => notify(`${s.name}: fecha abierta de nuevo`), notifyError),
    resolve(r: Resolution, onDone?: () => void) {
      const changesPrice = r.action !== "skip" && r.update_price;
      resolve.mutateAsync(r).then(() => {
        onDone?.();
        notify(`${s.name} ${DONE[r.action]}`, changesPrice ? undefined : () => back.mutateAsync(undefined).then(() => notify("Deshecho")));
        // The sheet shows its own error.
      }, onDone ? () => {} : notifyError);
    },
  };
}

const CHANGED: Record<ScheduleStatus, string> = { active: "activo de nuevo", paused: "en pausa", cancelled: "cancelado" };

export function useStatus(s: Schedule) {
  const change = useWrite((status: ScheduleStatus) => setStatus(s, status));
  return {
    pending: change.isPending,
    set: (status: ScheduleStatus) => change.mutate(status, { onError: notifyError, onSuccess: () => notify(`${s.name} ${CHANGED[status]}`) }),
  };
}
