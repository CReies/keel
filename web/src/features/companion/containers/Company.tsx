import { Suspense, useEffect, useState } from "react";
import { later } from "../../../shared/ui/blocks/later.tsx";
import { useCompany, useOut, useTalking } from "../facades/company.ts";
import { useFriend } from "../facades/friends.ts";

/**
 * Only this little is there from the start: the drawings, the life of the companion and what hides the egg are read
 * once the browser has nothing else to do. If they cannot be read, nothing is missing.
 */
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
  const friend = useFriend(unlocked && out ? companion : undefined);
  const inChat = path === "/banker";
  const isTalking = useTalking();
  if (!useRested()) return null;
  return (
    <Suspense>
      {!unlocked && <Egg path={path} />}
      {unlocked && !asked && inChat && <FirstTime />}
      {friend && <Companion key={friend.id} friend={friend} inChat={inChat || isTalking} />}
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
