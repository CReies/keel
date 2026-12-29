import { Toast } from "@base-ui/react/toast";
import { messageOf } from "./errors.ts";
import { tr } from "../language/tr.ts";

export const toasts = Toast.createToastManager();

/** Confirms an action. `undo` adds the button and leaves more time to use it. */
export function notify(title: string, undo?: () => Promise<unknown>) {
  const id = toasts.add({
    title,
    timeout: undo ? 8000 : 4000,
    ...(undo && {
      actionProps: {
        children: tr("Deshacer"),
        onClick() {
          toasts.close(id);
          undo().catch(notifyError);
        },
      },
    }),
  });
}

/** Only how many of how many, as dots. It is read aloud. */
export const notifyDots = (done: number, of: number) => void toasts.add({ title: tr("{done} de {of}", { done, of }), type: "dots", timeout: 3000, data: { done, of } });

export const notifyError = (e: unknown) =>
  void toasts.add({ title: messageOf(e), type: "error", priority: "high", timeout: 8000 });
