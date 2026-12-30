import type { ComponentProps } from "react";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useCompany } from "../facades/company.ts";
import { useFriend } from "../facades/friends.ts";
import { Face } from "./Face.tsx";
import { usePull } from "./pull.ts";

/** On the phone, the way to the Banker with the face of who keeps it company. That is its home: from there it is pulled out. */
export function BankerLink({ children, ...rest }: ComponentProps<typeof Link>) {
  const { unlocked, companion } = useCompany();
  const friend = useFriend(unlocked ? companion : undefined);
  const { isHome, wasPulled, events } = usePull();
  if (!friend) return <Link {...rest}>{children}</Link>;
  return (
    <Link {...rest} {...events} data-den="" onClick={(e) => wasPulled() && e.preventDefault()}>
      <Face friend={friend} isHome={isHome} />
      {children}
    </Link>
  );
}
