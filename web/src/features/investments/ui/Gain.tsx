import type { Currency } from "../../../api/types/Currency";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { percentText } from "../model/investments.ts";

/** What was won or lost, in words. */
export function Gain({ gain, value, currency }: { gain: number; value: number; currency: Currency }) {
  if (!gain) return null;
  const percent = percentText(gain, value - gain);
  return (
    <p>
      {gain > 0 ? "Has ganado " : "Has perdido "}
      <span className="gain">
        <Amount value={Math.abs(gain)} currency={currency} />
      </span>
      {percent && `, ${percent.replace("−", "")} de lo invertido`}.
    </p>
  );
}
