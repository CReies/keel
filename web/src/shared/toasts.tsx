import { Toast } from "@base-ui/react/toast";
import { messageOf } from "../api/client.ts";

const toasts = Toast.createToastManager();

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

export function Toasts() {
  return (
    <Toast.Provider toastManager={toasts} limit={2}>
      <Toast.Portal>
        <Toast.Viewport className="toasts">
          <List />
        </Toast.Viewport>
      </Toast.Portal>
    </Toast.Provider>
  );
}

function List() {
  return Toast.useToastManager().toasts.map((t) => (
    <Toast.Root key={t.id} toast={t} className="toast" swipeDirection="down">
      <Toast.Content className="toast-content">
        <Toast.Title className="toast-title" />
        <Toast.Action className="toast-action" />
      </Toast.Content>
    </Toast.Root>
  ));
}
