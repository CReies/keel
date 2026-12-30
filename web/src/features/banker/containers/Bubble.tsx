import { Suspense, useRef, useState } from "react";
import { tr } from "../../../shared/language/tr.ts";
import { later } from "../../../shared/ui/blocks/later.tsx";
import { Icon } from "../../../shared/ui/elements/Icon.tsx";
import { Face } from "../../companion/containers/Face.tsx";
import { usePull } from "../../companion/containers/pull.ts";
import { useBankerName, useCompany } from "../../companion/facades/company.ts";
import { useFriend } from "../../companion/facades/friends.ts";

const ChatPanel = later(() => import("./ChatPanel.tsx"));
const CHAT = "M4 5h16v11H11l-5 4v-4H4z";

/** On the computer, the Banker over any page. It has the face of who keeps it company, and is its home. */
export function Bubble() {
  const [isOpen, setIsOpen] = useState(false);
  const { unlocked, companion } = useCompany();
  const friend = useFriend(unlocked ? companion : undefined);
  const { name } = useBankerName();
  const { isHome, wasPulled, events } = usePull();
  const button = useRef<HTMLButtonElement>(null);
  return (
    <>
      {isOpen && (
        <Suspense>
          <ChatPanel
            onClose={() => {
              setIsOpen(false);
              button.current?.focus();
            }}
          />
        </Suspense>
      )}
      <button
        ref={button}
        type="button"
        className="bubble"
        aria-label={tr("Chat con {name}", { name })}
        aria-expanded={isOpen}
        {...(friend && { ...events, "data-den": "" })}
        onClick={() => !wasPulled() && setIsOpen(!isOpen)}
      >
        {friend ? <Face friend={friend} isHome={isHome} size={52} /> : <Icon d={CHAT} size={28} />}
      </button>
    </>
  );
}
