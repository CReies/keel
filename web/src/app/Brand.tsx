import { useState } from "react";
import { createPortal } from "react-dom";
import { useEffects } from "../features/appearance/facades/preferences.ts";
import { useStill } from "../shared/lib/device/media.ts";
import { countTaps } from "../shared/lib/device/taps.ts";
import { notify } from "../shared/lib/toasts.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { tr } from "../shared/language/tr.ts";

/** The hull of `public/icon.svg`. */
const HULL = "M96 176h320M96 176c0 112 64 176 160 192c96-16 160-80 160-192M256 176v256";

/** The way home. Who insists sees it set sail. */
export function Brand() {
  const still = useStill();
  const effects = useEffects();
  const [tap] = useState(() => countTaps(5));
  const [sails, setSails] = useState(false);
  return (
    <>
      <Link
        className="brand"
        href="/"
        aria-label={tr("Keel, ir al inicio")}
        translate="no"
        onClick={(e) => {
          // Already there, nothing is added to where to go back.
          if (location.pathname === "/") {
            e.preventDefault();
            scrollTo(0, 0);
          }
          if (!tap(e.timeStamp)) return;
          if (!still && effects === "on") setSails(true);
          else notify(tr("¡Buen viento y buena mar!"));
        }}
      >
        <svg viewBox="64 144 384 320" aria-hidden="true">
          <path d={HULL} />
        </svg>
        {tr("Keel")}
      </Link>
      {sails && !still && createPortal(<Voyage onEnd={() => setSails(false)} />, document.body)}
    </>
  );
}

/** It crosses the screen once, over everything and in the way of nothing. */
const Voyage = ({ onEnd }: { onEnd: () => void }) => (
  <div className="voyage" aria-hidden="true">
    <svg className="boat" viewBox="0 0 512 464" onAnimationEnd={(e) => e.target === e.currentTarget && onEnd()}>
      <g>
        <path className="sail" d="M280 24v128h136zM232 56v96H120z" />
        <path className="hull" d="M96 176c0 112 64 176 160 192c96-16 160-80 160-192z" />
        <path d={HULL} />
      </g>
    </svg>
    <svg className="waves">
      <pattern id="wave" width="60" height="16" patternUnits="userSpaceOnUse">
        <path d="M0 8q15-10 30 0t30 0" />
      </pattern>
      <rect width="100%" height="16" fill="url(#wave)" />
    </svg>
  </div>
);
