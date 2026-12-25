import type { Mismatch } from "../../../api/types/Mismatch";
import type { PriceIncrease } from "../../../api/types/PriceIncrease";
import type { Schedule } from "../../../api/types/Schedule";
import { today } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useResolve } from "../facades/actions.ts";
import { percentUp, schedulePath } from "../model/schedules.ts";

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
        El banco cobró <strong><Amount value={m.charged.amount} currency={s.currency} /></strong> por <Link href={schedulePath(s.id)}>{s.name}</Link> el <Day date={m.charged.date} />, y aquí quedó registrado{" "}
        <Amount value={m.recorded} currency={s.currency} />. Están los dos.
      </p>
      <button type="button" className="button" disabled={pending} onClick={() => resolve({ action: "link", transaction_id: m.charged.transaction_id, update_price: true })}>
        Dejar solo el del banco
      </button>
    </>
  );
}

const IncreaseNotice = ({ schedule: s, increase: i }: { schedule: Schedule; increase: PriceIncrease }) => (
  <p>
    <Link href={schedulePath(s.id)}>{s.name}</Link> {i.from > today() ? "sube" : "subió"} de <Amount value={i.previous} currency={s.currency} /> a{" "}
    <strong><Amount value={i.amount} currency={s.currency} /></strong> desde el <Day date={i.from} />, un {percentUp(i.previous, i.amount)}&nbsp;% más.
  </p>
);
