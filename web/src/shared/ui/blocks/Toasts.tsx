import { Toast } from "@base-ui/react/toast";
import { toasts } from "../../lib/toasts.ts";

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

type DotsData = { done: number; of: number };
const Dots = ({ done, of }: DotsData) => (
  <span className="toast-dots" aria-hidden="true">
    {Array.from({ length: of }, (_, i) => (
      <i key={i} className={i < done ? "full" : undefined} />
    ))}
  </span>
);

function List() {
  return Toast.useToastManager().toasts.map((t) => (
    <Toast.Root key={t.id} toast={t} className="toast" swipeDirection="down">
      <Toast.Content className="toast-content">
        <Toast.Title className={t.type === "dots" ? "sr-only" : "toast-title"} />
        {t.type === "dots" && <Dots {...(t.data as DotsData)} />}
        <Toast.Action className="toast-action" />
      </Toast.Content>
    </Toast.Root>
  ));
}
