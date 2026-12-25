import type { Currency } from "../../../api/types/Currency";
import type { GoalClosing } from "../../../api/types/GoalClosing";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";

/** How a goal ended. */
export const Ending = ({ closing, currency }: { closing: GoalClosing; currency: Currency }) => (
  <p>
    Es lo que tenías ahorrado al terminar, el {shortDate(closing.date)}.
    {closing.spent !== null && (
      <>
        {" "}
        La compra costó <Amount value={closing.spent} currency={currency} />.
      </>
    )}
  </p>
);
