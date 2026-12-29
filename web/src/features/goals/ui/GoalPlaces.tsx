import type { Account } from "../../../api/types/accounts/Account";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalPlace } from "../../../api/types/goals/GoalPlace";
import { formatDecimal } from "../../../shared/lib/money/decimal.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { accountPath } from "../../accounts/model/accounts.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** In which accounts the money of a goal is. */
export const GoalPlaces = ({ goal: g, accounts }: { goal: Goal; accounts: Account[] }) => (
  <section className="holding" aria-labelledby="t-places">
    <h2 id="t-places">{tr("Dónde está")}</h2>
    <dl className="breakdown">
      {g.places.map((p) => (
        <Place key={p.account_id} place={p} account={accounts.find((a) => a.id === p.account_id)} currency={g.currency} />
      ))}
    </dl>
    {!g.places.length && <p className="muted">{tr("Todavía no has dicho qué dinero es para este objetivo.")}</p>}
  </section>
);

const Place = ({ place: p, account, currency }: { place: GoalPlace; account: Account | undefined; currency: Currency }) => (
  <div>
    <dt>
      {account && <Link href={accountPath(account)}>{account.name}</Link>}
      {p.share.by === "percent" && <span className="muted"> {formatDecimal(p.share.percent)} %</span>}
      {p.covered < p.wanted && (
        <span className="status error">
          {rich("Le asignaste {amount}", { amount: <Amount value={p.wanted} currency={currency} /> })}
        </span>
      )}
    </dt>
    <dd>
      <Amount value={p.covered} currency={currency} />
    </dd>
  </div>
);
