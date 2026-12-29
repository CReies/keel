import { Suspense } from "react";
import { later, Unread } from "../../../shared/ui/blocks/later.tsx";
import { Loading } from "../../../shared/ui/blocks/states.tsx";
import { tr } from "../../../shared/language/tr.ts";

const Import = later(() => import("./Import.tsx"), Unread);

/** It is used now and then: it is not read when opening Keel. */
export const ImportPage = () => (
  <Suspense fallback={<Loading title={tr("Importar")} />}>
    <Import />
  </Suspense>
);
