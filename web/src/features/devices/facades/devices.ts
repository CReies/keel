import { useMutation } from "@tanstack/react-query";
import { enter, loadGoogle } from "../../../infrastructure/drive/google.ts";
import { shareFromNow, syncNow } from "../../../infrastructure/local/devices.ts";
import { beginSharing, closeWith, enterSharing, sharingState } from "../../../infrastructure/local/keel.ts";
export { useDevices } from "../../../infrastructure/local/devices.ts";

/** The window of Google only opens right after the touch: it has to be there before. */
export const prepareGoogle = () => void loadGoogle().catch(() => {});

/** Whether somebody already shares in that account. */
export const useConnect = () => useMutation({ mutationFn: async () => sharingState(await enter()) });
export const useReconnect = () =>
  useMutation({
    async mutationFn() {
      await enter();
      await syncNow();
    },
  });
/** The recovery code. */
export const useClose = () => useMutation({ mutationFn: closeWith });
export const useBegin = () =>
  useMutation({
    async mutationFn() {
      await beginSharing();
      await shareFromNow();
    },
  });
export const useEnter = () =>
  useMutation({
    async mutationFn(how: { phrase: string } | { code: string }) {
      await enterSharing(await enter(), how);
      await shareFromNow();
    },
  });
