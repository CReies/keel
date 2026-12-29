import { Suspense } from "react";
import { later, Unread } from "../../../shared/ui/blocks/later.tsx";
import { Loading } from "../../../shared/ui/blocks/states.tsx";

const PluginList = later(() => import("./PluginList.tsx"), Unread);

export const PluginSettings = () => (
  <Suspense fallback={<Loading />}>
    <PluginList />
  </Suspense>
);
