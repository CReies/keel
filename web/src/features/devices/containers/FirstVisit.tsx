import { Fragment, Suspense, type ReactNode } from "react";
import { tr } from "../../../shared/language/tr.ts";
import { later, Unread } from "../../../shared/ui/blocks/later.tsx";
import { Loading } from "../../../shared/ui/blocks/states.tsx";

const Welcome = __LOCAL__ ? later(() => import("./Welcome.tsx"), Unread) : Fragment;

/** With a server there is nothing to connect: `children` is all there is. */
export const FirstVisit = ({ children }: { children: ReactNode }) => (
  <Suspense fallback={<Loading title={tr("Panel")} />}>
    <Welcome>{children}</Welcome>
  </Suspense>
);
