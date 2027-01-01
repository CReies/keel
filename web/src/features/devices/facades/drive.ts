import { useMutation } from "@tanstack/react-query";
import { enter } from "../../../infrastructure/drive/google.ts";
import { checkDevice } from "../../../infrastructure/local/devices.ts";
import { driveCopies, eraseDrive, leaveSharing, openDriveCopy } from "../../../infrastructure/local/keel.ts";
import { save } from "../../../infrastructure/local/links.ts";
import { dayOf } from "../../../shared/lib/dates.ts";

/** The copies that were left in Drive while synchronizing. */
export const useDriveCopies = () => useMutation({ mutationFn: async () => driveCopies(await enter()) });
export const useSaveCopy = () =>
  useMutation({
    async mutationFn({ name, at }: { name: string; at: number }) {
      const bytes = await openDriveCopy(await enter(), name);
      save(new Blob([bytes], { type: "application/vnd.sqlite3" }), `keel-${dayOf(at / 1000)}.db`);
    },
  });

/** This device goes on alone, with what it has. */
export const useLeave = () => useMutation({ mutationFn: leaveSharing, onSuccess: checkDevice });
export const useErase = () => useMutation({ mutationFn: async () => eraseDrive(await enter()), onSuccess: checkDevice });
