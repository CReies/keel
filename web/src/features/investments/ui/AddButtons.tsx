export type Add = (what: "cdt" | "asset") => void;

export const AddButtons = ({ onAdd, strong = false }: { onAdd: Add; strong?: boolean }) => (
  <div className="actions">
    <button type="button" className={strong ? "button strong" : "button"} onClick={() => onAdd("cdt")}>
      Agregar CDT
    </button>
    <button type="button" className="button" onClick={() => onAdd("asset")}>
      Agregar fondo o acción
    </button>
  </div>
);
