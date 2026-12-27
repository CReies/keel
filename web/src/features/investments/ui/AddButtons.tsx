import type { AssetKind } from "../../../api/types/AssetKind";

export type Addable = "cdt" | AssetKind;
export type Add = (what: Addable) => void;

export const AddButtons = ({ onAdd, strong = false }: { onAdd: Add; strong?: boolean }) => (
  <div className="actions">
    <button type="button" className={strong ? "button strong" : "button"} onClick={() => onAdd("fund")}>
      Buscar fondo
    </button>
    <button type="button" className="button" onClick={() => onAdd("stock")}>
      Agregar acción
    </button>
    <button type="button" className="button" onClick={() => onAdd("cdt")}>
      Agregar CDT
    </button>
  </div>
);
