import type { ReactNode } from "react";
import { BANK, Icon, NEXT } from "../../../shared/ui/elements/Icon.tsx";

type Props = { name: string; about: string; onOpen?: () => void; children?: ReactNode };

/** With `onOpen`, the whole row opens it. Otherwise it brings its own button. */
export function PluginRow({ name, about, onOpen, children }: Props) {
  const text = (
    <>
      <Icon d={BANK} />
      <span className="item-text">
        <span className="item-name">{name}</span>
        <span className="status muted">{about}</span>
      </span>
    </>
  );
  return (
    <li>
      {onOpen ? (
        <button type="button" className="item" onClick={onOpen}>
          {text}
          <Icon d={NEXT} size={18} />
        </button>
      ) : (
        <div className="item">
          {text}
          {children}
        </div>
      )}
    </li>
  );
}
