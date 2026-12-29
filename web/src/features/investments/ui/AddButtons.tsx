import type { AssetKind } from "../../../api/types/investments/AssetKind";
import { tr } from "../../../shared/language/tr.ts";

export type Addable = "cdt" | AssetKind;
export type Add = (what: Addable) => void;

export const AddButtons = ({ onAdd, strong = false }: { onAdd: Add; strong?: boolean }) => (
  <div className="actions">
    <button type="button" className={strong ? "button strong" : "button"} onClick={() => onAdd("fund")}>
      {tr("Buscar fondo")}
    </button>
    <button type="button" className="button" onClick={() => onAdd("stock")}>
      {tr("Agregar acción")}
    </button>
    <button type="button" className="button" onClick={() => onAdd("cdt")}>
      {tr("Agregar CDT")}
    </button>
  </div>
);
