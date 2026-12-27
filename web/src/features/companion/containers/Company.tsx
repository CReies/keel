import { lazy, Suspense, useEffect, useState, type ComponentType } from "react";
import { useCompany, useOut } from "../facades/company.ts";

/**
 * Only this little is there from the start: the drawings, the life of the companion and what hides the egg are read
 * once the browser has nothing else to do. If they cannot be read, nothing is missing.
 */
const later = <P extends object>(read: () => Promise<{ default: ComponentType<P> }>) => lazy(() => read().catch((): { default: ComponentType<P> } => ({ default: () => null })));
const Egg = later(() => import("./Egg.tsx"));
const Companion = later(() => import("./Companion.tsx"));
const FirstTime = later(() => import("./FirstTime.tsx"));
const Choice = later(() => import("./Choice.tsx"));

function useRested() {
  const [rested, setRested] = useState(false);
  useEffect(() => {
    if (!window.requestIdleCallback) {
      const timer = setTimeout(() => setRested(true), 800);
      return () => clearTimeout(timer);
    }
    const waiting = requestIdleCallback(() => setRested(true), { timeout: 4000 });
    return () => cancelIdleCallback(waiting);
  }, []);
  return rested;
}

/** The egg until it is found enough times, and then who was chosen. */
export function Company({ path }: { path: string }) {
  const { unlocked, asked, companion } = useCompany();
  const out = useOut() === "out";
  const inChat = path === "/banker";
  if (!useRested()) return null;
  return (
    <Suspense>
      {!unlocked && <Egg path={path} />}
      {unlocked && !asked && inChat && <FirstTime />}
      {unlocked && companion && out && <Companion key={companion} id={companion} inChat={inChat} />}
    </Suspense>
  );
}

/** In the settings, for whoever already found it. */
export function CompanySettings() {
  const { unlocked } = useCompany();
  return (
    unlocked && (
      <Suspense>
        <Choice />
      </Suspense>
    )
  );
}
