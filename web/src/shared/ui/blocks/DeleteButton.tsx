import { useState } from "react";
import { tr } from "../../language/tr.ts";

/** Deleting cannot be undone here: it asks once more in the same place. */
export function DeleteButton({ name, pending, onConfirm }: { name: string; pending: boolean; onConfirm: () => void }) {
  const [asking, setAsking] = useState(false);
  if (!asking) {
    return (
      <button type="button" className="button danger" onClick={() => setAsking(true)}>
        {tr("Eliminar")}
      </button>
    );
  }
  return (
    <>
      <button type="button" className="button danger wrap" disabled={pending} onClick={onConfirm}>
        {tr("Sí, eliminar {name}", { name })}
      </button>
      <button type="button" className="button quiet" onClick={() => setAsking(false)}>
        {tr("No")}
      </button>
    </>
  );
}
