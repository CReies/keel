import { Day } from "../../../shared/ui/elements/Day.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useRates } from "../../investments/facades/rates.ts";
import type { Account } from "../../../api/types/accounts/Account";
import type { Currency } from "../../../api/types/shared/Currency";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { BigFigure } from "../../../shared/ui/elements/BigFigure.tsx";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { accountPath, groupAccounts, type AccountGroup } from "../../accounts/model/accounts.ts";
import { GoalsLine } from "../../goals/containers/GoalsLine.tsx";
import { Soon } from "../../schedules/containers/Soon.tsx";
import { rateText } from "../../investments/model/investments.ts";
import { toMain } from "../../../shared/lib/money/decimal.ts";
import { RegionProposal } from "../../region/containers/RegionProposal.tsx";
import { FirstVisit } from "../../devices/containers/FirstVisit.tsx";
import { Month } from "./Month.tsx";
import { currencyName } from "../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { ImportLink } from "../../../shared/ui/elements/ImportLink.tsx";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

export function Dashboard() {
  const q = useAccounts();
  if (q.isPending) return <Loading title={tr("Panel")} />;
  if (q.isError) return <Failure title={tr("Panel")} error={q.error} onRetry={() => void q.refetch()} />;
  const active = q.data.filter((c) => !c.archived);
  if (!active.length) {
    return (
      <FirstVisit>
        <div className="empty welcome">
          <h1>{tr("Empieza por tus cuentas")}</h1>
          <p>{tr("Agrega cada banco, billetera o efectivo con su saldo de hoy, o importa tus extractos y tu historial de Actual.")}</p>
          <div className="actions">
            <Link className="button strong" href="/cuentas">
              {tr("Agregar cuentas")}
            </Link>
            <ImportLink />
          </div>
          <RegionProposal />
        </div>
      </FirstVisit>
    );
  }
  const groups = groupAccounts(active);
  return (
    <div className="dashboard">
      <div>
        <section className="holdings" aria-labelledby="t-holdings">
          <h1 id="t-holdings">{tr("Tengo en cuentas")}</h1>
          {[...Map.groupBy(groups, (g) => g.currency)].map(([currency, own], i) => {
            const [only] = own;
            // Another currency with a single account fits on one line: its total is the same figure.
            if (i > 0 && own.length === 1 && only!.accounts.length === 1) {
              return <AccountLine key={currency} account={only!.accounts[0]!} className="other-currency" />;
            }
            return <CurrencyTotal key={currency} currency={currency} groups={own} />;
          })}
          <InMain accounts={active} />
          <GoalsLine />
        </section>
        <Soon />
      </div>
      <Month />
    </div>
  );
}

/** Everything together, with other currencies at the rate of the day. */
function InMain({ accounts }: { accounts: Account[] }) {
  const main = mainCurrency();
  const { data: rates = [] } = useRates();
  const foreign = [...new Set(accounts.map((a) => a.currency))].filter((c) => c !== main);
  const used = foreign.map((c) => rates.find((r) => r.currency === c));
  if (!foreign.length || used.some((r) => !r)) return null;
  const rateOf = (c: Currency) => rates.find((r) => r.currency === c)!.rate;
  const total = accounts.reduce((s, a) => s + (a.currency === main ? a.value : toMain(a.value, rateOf(a.currency))), 0);
  return (
    <div className="in-pesos">
      <p className="line total">
        <span>{tr("Todo en {currency}", { currency: currencyName(main) })}</span>
        <Amount value={total} />
      </p>
      {used.map((r) => (
        <p key={r!.currency} className="muted">
          {rich("{rateText}, del {date}.", { rateText: rateText(r!), date: <Day date={r!.date} /> })}
        </p>
      ))}
    </div>
  );
}

const GROUP_NAME = { accounts: "", investments: tr("Inversiones"), lent: tr("Me deben"), cards: tr("Debo en tarjetas"), borrowed: tr("Debo en préstamos") };

function CurrencyTotal({ currency, groups }: { currency: Currency; groups: AccountGroup[] }) {
  const available = groups.find((g) => g.section === "accounts");
  const rest = groups.filter((g) => g !== available);
  return (
    <div className="sum">
      <BigFigure className="grand-total" value={available?.total ?? 0} currency={currency} />
      <ul>
        {available?.accounts.map((c) => (
          <li key={c.id}>
            <AccountLine account={c} />
          </li>
        ))}
      </ul>
      {rest.map((g) => (
        <details key={g.section} className="sum-group">
          <summary className="line">
            <span>{GROUP_NAME[g.section]}</span>
            <Amount value={g.total} currency={currency} />
          </summary>
          <ul>
            {g.accounts.map((c) => (
              <li key={c.id}>
                <AccountLine account={c} />
              </li>
            ))}
            {g.section === "cards" && (
              <li className="line">
                <Link href="/tarjetas">{tr("Ver cupos y pagos")}</Link>
              </li>
            )}
            {(g.section === "lent" || g.section === "borrowed") && (
              <li className="line">
                <Link href="/prestamos">{tr("Ver préstamos")}</Link>
              </li>
            )}
            {(g.section === "cards" || g.section === "borrowed") && (
              <li className="line">
                <Link href="/cuotas">{tr("Ver cuotas")}</Link>
              </li>
            )}
            {g.section === "investments" && (
              <li className="line">
                <Link href="/inversiones">{tr("Ver inversiones")}</Link>
              </li>
            )}
          </ul>
        </details>
      ))}
      {rest.length > 0 && (
        <p className="line total">
          <span>{tr("Patrimonio")}</span>
          <Amount value={groups.reduce((a, g) => a + g.total, 0)} currency={currency} />
        </p>
      )}
    </div>
  );
}

function AccountLine({ account, className = "" }: { account: Account; className?: string }) {
  return (
    <div className={`line ${className}`}>
      <Link href={accountPath(account)}>{account.name}</Link>
      <Amount value={account.value} currency={account.currency} />
    </div>
  );
}
