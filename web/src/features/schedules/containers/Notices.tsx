import type { Mismatch } from "../../../api/types/schedules/Mismatch";
import type { PriceIncrease } from "../../../api/types/schedules/PriceIncrease";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import { today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useResolve } from "../facades/actions.ts";
import { percentUp, schedulePath } from "../model/schedules.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

/** What went up, and what the bank charged differently. */
export function Notices({ schedules }: { schedules: Schedule[] }) {
  const list = schedules.filter((s) => s.increase || s.mismatch);
  if (!list.length) return null;
  return (
    <div className="notices">
      {list.map((s) => (
        <div key={s.id}>
          {s.increase && <IncreaseNotice schedule={s} increase={s.increase} />}
          {s.mismatch && <MismatchNotice schedule={s} mismatch={s.mismatch} />}
        </div>
      ))}
    </div>
  );
}

function MismatchNotice({ schedule: s, mismatch: m }: { schedule: Schedule; mismatch: Mismatch }) {
  const { resolve, pending } = useResolve(s, m.date);
  return (
    <>
      <p>
        {rich("El banco cobró {strong} por {link} el {date}, y aquí quedó registrado {amount}. Están los dos.", { strong: <strong><Amount value={m.charged.amount} currency={s.currency} /></strong>, link: <Link href={schedulePath(s.id)}>{s.name}</Link>, date: <Day date={m.charged.date} />, amount: <Amount value={m.recorded} currency={s.currency} /> })}
      </p>
      <button type="button" className="button" disabled={pending} onClick={() => resolve({ action: "link", transaction_id: m.charged.transaction_id, update_price: true })}>
        {tr("Dejar solo el del banco")}
      </button>
    </>
  );
}

const IncreaseNotice = ({ schedule: s, increase: i }: { schedule: Schedule; increase: PriceIncrease }) => (
  <p>
    {rich(i.from > today() ? "{name} sube de {before} a {amount} desde el {date}, un {percent}\u00a0% más." : "{name} subió de {before} a {amount} desde el {date}, un {percent}\u00a0% más.", {
      name: <Link href={schedulePath(s.id)}>{s.name}</Link>,
      before: <Amount value={i.previous} currency={s.currency} />,
      amount: <strong><Amount value={i.amount} currency={s.currency} /></strong>,
      date: <Day date={i.from} />,
      percent: percentUp(i.previous, i.amount),
    })}
  </p>
);
