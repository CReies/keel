import type { Currency } from "../../../api/types/shared/Currency";
import type { GoalClosing } from "../../../api/types/goals/GoalClosing";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { rich } from "../../../shared/language/Rich.tsx";

/** How a goal ended. */
export const Ending = ({ closing, currency }: { closing: GoalClosing; currency: Currency }) => (
  <p>
    {rich("Es lo que tenías ahorrado al terminar, el {date}.", { date: <Day date={closing.date} /> })}
    {closing.spent !== null && (
      <>
        {" "}{rich("La compra costó {amount}.", { amount: <Amount value={closing.spent} currency={currency} /> })}
      </>
    )}
  </p>
);
