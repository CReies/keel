import type { ReactNode } from "react";
import { messageOf } from "../../lib/errors.ts";
import { tr } from "../../language/tr.ts";

export function SheetFoot({ error, pending, label, children }: { error: unknown; pending: boolean; label: string; children?: ReactNode }) {
  return (
    <footer className="sheet-foot">
      {Boolean(error) && (
        <p className="error" role="alert">
          {messageOf(error)}
        </p>
      )}
      <button className="button strong" disabled={pending}>
        {pending ? tr("Guardando…") : label}
      </button>
      {children}
    </footer>
  );
}
