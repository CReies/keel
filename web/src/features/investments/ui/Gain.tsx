import type { Currency } from "../../../api/types/shared/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { percentText } from "../model/investments.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** What was won or lost, in words. */
export function Gain({ gain, value, currency }: { gain: number; value: number; currency: Currency }) {
  if (!gain) return null;
  const percent = percentText(gain, value - gain);
  const amount = <span className="gain"><Amount value={Math.abs(gain)} currency={currency} /></span>;
  const share = percent?.replace("−", "");
  return (
    <p>
      {share
        ? rich(gain > 0 ? "Has ganado {amount}, {percent} de lo invertido." : "Has perdido {amount}, {percent} de lo invertido.", { amount, percent: share })
        : rich(gain > 0 ? "Has ganado {amount}." : "Has perdido {amount}.", { amount })}
    </p>
  );
}
