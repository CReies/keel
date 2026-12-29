import { fill } from "../../../shared/language/fill.ts";
import type { Resolution } from "../../../api/types/schedules/Resolution";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import type { ScheduleStatus } from "../../../api/types/schedules/ScheduleStatus";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { answer, reopen, setStatus } from "../services/schedules.ts";
import { tr } from "../../../shared/language/tr.ts";

const DONE: Record<Resolution["action"], string> = { record: tr("{name} registrado"), link: tr("{name} enlazado"), skip: tr("{name} omitido") };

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
    reopen: () => void back.mutateAsync(undefined).then(() => notify(tr("{name}: fecha abierta de nuevo", { name: s.name })), notifyError),
    resolve(r: Resolution, onDone?: () => void) {
      const changesPrice = r.action !== "skip" && r.update_price;
      resolve.mutateAsync(r).then(() => {
        onDone?.();
        notify(fill(DONE[r.action], { name: s.name }), changesPrice ? undefined : () => back.mutateAsync(undefined).then(() => notify(tr("Deshecho"))));
        // The sheet shows its own error.
      }, onDone ? () => {} : notifyError);
    },
  };
}

const CHANGED: Record<ScheduleStatus, string> = {
  active: tr("{name} activo de nuevo"),
  paused: tr("{name} en pausa"),
  cancelled: tr("{name} cancelado"),
};

export function useStatus(s: Schedule) {
  const change = useWrite((status: ScheduleStatus) => setStatus(s, status));
  return {
    pending: change.isPending,
    set: (status: ScheduleStatus) => change.mutate(status, { onError: notifyError, onSuccess: () => notify(fill(CHANGED[status], { name: s.name })) }),
  };
}
