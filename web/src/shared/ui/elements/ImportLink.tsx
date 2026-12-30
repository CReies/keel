import { tr } from "../../language/tr.ts";
import { Link } from "./Link.tsx";

export const ImportLink = () => (
  <Link className="button" href="/importar">
    {tr("Importar")}
  </Link>
);
