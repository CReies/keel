import { lazy, type ComponentType } from "react";
import { Failure } from "./states.tsx";

/** What is read only when it is needed. If it cannot be, `or` is there instead: nothing, unless something else is said. */
export const later = <P extends object>(read: () => Promise<{ default: ComponentType<P> }>, or: ComponentType<P> = () => null) =>
  lazy(() => read().catch((): { default: ComponentType<P> } => ({ default: or })));

/** For a whole screen: it says so, and tries again. */
export const Unread = () => <Failure error={undefined} onRetry={() => location.reload()} />;
