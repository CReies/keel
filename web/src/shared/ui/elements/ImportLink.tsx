import { isLocal } from "../../lib/edition.ts";
import { tr } from "../../language/tr.ts";
import { Link } from "./Link.tsx";

/** To where the files are read, that for now needs a server. */
export const ImportLink = () =>
  isLocal ? null : (
    <Link className="button" href="/importar">
      {tr("Importar")}
    </Link>
  );
