import type { AssetPrice } from "../../../api/types/AssetPrice";
import { shortDate } from "../../../shared/lib/dates.ts";
import { formatDecimal } from "../../../shared/lib/decimal.ts";
import { notifyError } from "../../../shared/lib/toasts.ts";
import { useDeletePrice } from "../facades/assets.ts";

/** A price written by hand, that can be taken back. */
export function TypedPrice({ asset, price: p, symbol }: { asset: string; price: AssetPrice; symbol: string }) {
  const remove = useDeletePrice(asset, p.date);
  return (
    <li>
      <span>{shortDate(p.date)}</span>
      <span>{`${symbol}\u00a0${formatDecimal(p.price)}`}</span>
      <button type="button" className="button quiet" disabled={remove.isPending} aria-label={`Quitar el precio del ${shortDate(p.date)}`} onClick={() => remove.mutate(undefined, { onError: notifyError })}>
        Quitar
      </button>
    </li>
  );
}
