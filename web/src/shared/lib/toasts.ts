import { Toast } from "@base-ui/react/toast";
import { messageOf } from "./errors.ts";

export const toasts = Toast.createToastManager();

/** Confirms an action. `undo` adds the button and leaves more time to use it. */
export function notify(title: string, undo?: () => Promise<unknown>) {
  const id = toasts.add({
    title,
    timeout: undo ? 8000 : 4000,
    ...(undo && {
      actionProps: {
        children: "Deshacer",
        onClick() {
          toasts.close(id);
          undo().catch(notifyError);
        },
      },
    }),
  });
}

export const notifyError = (e: unknown) =>
  void toasts.add({ title: messageOf(e), type: "error", priority: "high", timeout: 8000 });
