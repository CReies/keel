import type { Currency } from "../../../api/types/Currency";
import type { GoalClosing } from "../../../api/types/GoalClosing";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";

/** How a goal ended. */
export const Ending = ({ closing, currency }: { closing: GoalClosing; currency: Currency }) => (
  <p>
    Es lo que tenías ahorrado al terminar, el <Day date={closing.date} />.
    {closing.spent !== null && (
      <>
        {" "}
        La compra costó <Amount value={closing.spent} currency={currency} />.
      </>
    )}
  </p>
);
