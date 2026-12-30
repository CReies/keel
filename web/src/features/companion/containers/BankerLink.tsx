import { useRef, type ComponentProps, type PointerEvent } from "react";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useCompany, useOut } from "../facades/company.ts";
import { carry, letGo } from "../facades/den.ts";
import { useFriend } from "../facades/friends.ts";
import { Face } from "./Face.tsx";

/** From here on, it is not a touch. */
const PULLED = 8;

/** The way to the Banker, with the face of who keeps it company. That is its home: from there it is pulled out. */
export function BankerLink({ children, ...rest }: ComponentProps<typeof Link>) {
  const { unlocked, companion } = useCompany();
  const isHome = useOut() === "away";
  const friend = useFriend(unlocked ? companion : undefined);
  const from = useRef<{ x: number; y: number; isPulled: boolean }>(undefined);
  if (!friend) return <Link {...rest}>{children}</Link>;

  function move(e: PointerEvent) {
    const start = from.current;
    if (!start) return;
    if (!start.isPulled && Math.hypot(e.clientX - start.x, e.clientY - start.y) < PULLED) return;
    if (!start.isPulled) e.currentTarget.setPointerCapture(e.pointerId);
    start.isPulled = true;
    carry({ x: e.clientX, y: e.clientY });
  }
  return (
    <Link
      {...rest}
      data-den=""
      draggable={false}
      style={isHome ? { touchAction: "none" } : undefined}
      onPointerDown={(e) => {
        from.current = isHome && e.button === 0 ? { x: e.clientX, y: e.clientY, isPulled: false } : undefined;
      }}
      onPointerMove={move}
      onPointerUp={() => {
        letGo();
        // The click comes after, and it still has to know.
        setTimeout(() => (from.current = undefined));
      }}
      onPointerCancel={() => {
        letGo();
        from.current = undefined;
      }}
      onClick={(e) => from.current?.isPulled && e.preventDefault()}
      onContextMenu={(e) => from.current && e.preventDefault()}
    >
      <Face friend={friend} isHome={isHome} />
      {children}
    </Link>
  );
}
