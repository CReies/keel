import { useRegion } from "../../../shared/lib/region.ts";
import { Icon, NEXT } from "../../../shared/ui/elements/Icon.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { summaryOf } from "../model/region.ts";

export function RegionLink() {
  const { region } = useRegion();
  return (
    <ul className="item-list">
      <li>
        <Link className="item" href="/pais">
          <span className="item-text">
            <span className="item-name">País y moneda</span>
            <span className="status muted">{summaryOf(region)}</span>
          </span>
          <Icon d={NEXT} size={18} />
        </Link>
      </li>
    </ul>
  );
}
