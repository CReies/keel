import { Suspense, type ComponentType } from "react";
import { later, Unread } from "../../../shared/ui/blocks/later.tsx";
import { Loading } from "../../../shared/ui/blocks/states.tsx";

/** The settings that are opened now and then are not read when opening Keel. */
function rare(read: () => Promise<{ default: ComponentType }>) {
  const View = later(read, Unread);
  return () => (
    <Suspense fallback={<Loading />}>
      <View />
    </Suspense>
  );
}

export const Copies = __LOCAL__ ? rare(() => import("./Copies.tsx")) : () => null;
export const Devices = __LOCAL__ ? rare(() => import("../../devices/containers/Devices.tsx")) : () => null;
export const Users = rare(() => import("../../session/containers/Users.tsx"));
export const RegionSettings = rare(() => import("../../region/containers/RegionSettings.tsx"));
export const BankerSettings = rare(() => import("../../banker/containers/BankerSettings.tsx"));
