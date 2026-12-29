import { Drawer } from "@base-ui/react/drawer";
import type { ReactNode, RefObject } from "react";
import { useWide } from "../../lib/device/media.ts";
import { tr } from "../../language/tr.ts";

/** On the phone it rises from the bottom and closes by swiping. On the computer it enters from the right. */
export function Sheet(p: {
  title: string;
  open: boolean;
  onClose: () => void;
  focusRef?: RefObject<HTMLElement | null>;
  children: ReactNode;
}) {
  const side = useWide() ? "right" : "down";
  return (
    <Drawer.Root open={p.open} swipeDirection={side} onOpenChange={(a) => !a && p.onClose()}>
      <Drawer.Portal>
        <Drawer.Backdrop className="backdrop" />
        <Drawer.Viewport className={`sheet-frame ${side}`}>
          <Drawer.Popup className={`sheet ${side}`} {...(p.focusRef && { initialFocus: p.focusRef })}>
            <header className="sheet-head">
              <Drawer.Title className="sheet-title">{p.title}</Drawer.Title>
              <Drawer.Close className="button quiet">{tr("Cerrar")}</Drawer.Close>
            </header>
            <Drawer.Content className="sheet-body">{p.children}</Drawer.Content>
          </Drawer.Popup>
        </Drawer.Viewport>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
