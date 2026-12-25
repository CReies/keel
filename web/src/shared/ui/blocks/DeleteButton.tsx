import { useState } from "react";

/** Deleting cannot be undone here: it asks once more in the same place. */
export function DeleteButton({ name, pending, onConfirm }: { name: string; pending: boolean; onConfirm: () => void }) {
  const [asking, setAsking] = useState(false);
  if (!asking) {
    return (
      <button type="button" className="button danger" onClick={() => setAsking(true)}>
        Eliminar
      </button>
    );
  }
  return (
    <>
      <button type="button" className="button danger wrap" disabled={pending} onClick={onConfirm}>
        Sí, eliminar {name}
      </button>
      <button type="button" className="button quiet" onClick={() => setAsking(false)}>
        No
      </button>
    </>
  );
}
