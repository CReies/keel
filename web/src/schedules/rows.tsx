import { useState } from "react";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import type { CalendarItem } from "../api/types/CalendarItem";
import type { Candidate } from "../api/types/Candidate";
import type { PendingOccurrence } from "../api/types/PendingOccurrence";
import type { Schedule } from "../api/types/Schedule";
import { shortDate, today, relativeDay } from "../shared/lib/dates.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { useResolve } from "./actions.ts";
import { ConfirmSheet } from "./ConfirmSheet.tsx";
import { ISSUE_TEXT, itemPath, percentUp, schedulePath } from "./model.ts";

/** A date that can be answered. */
export interface OpenDate {
  date: string;
  amount: number;
  candidate: Candidate | null;
}

export function ConfirmButton({ schedule, occurrence, label = "Confirmar" }: { schedule: Schedule; occurrence: OpenDate; label?: string }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" className="button" aria-label={`${label} ${schedule.name}, ${shortDate(occurrence.date)}`} onClick={() => setOpen(true)}>
        {label}
      </button>
      <ConfirmSheet schedule={schedule} occurrence={occurrence} open={open} onClose={() => setOpen(false)} />
    </>
  );
}

export function SkipButton({ schedule, date, label = "Omitir" }: { schedule: Schedule; date: string; label?: string }) {
  const { resolve, pending } = useResolve(schedule, date);
  return (
    <button type="button" className="button quiet" disabled={pending} aria-label={`${label} ${schedule.name}, ${shortDate(date)}`} onClick={() => resolve({ action: "skip" })}>
      {label}
    </button>
  );
}

/** A date that arrived and waits for an answer. */
export function PendingRow({ schedule: s, occurrence: o, linked = true }: { schedule: Schedule; occurrence: PendingOccurrence; linked?: boolean }) {
  return (
    <li className="agenda-row">
      <div>
        {linked ? <Link href={schedulePath(s.id)}>{s.name}</Link> : <span>{shortDate(o.date)}</span>}
        <p className="muted">
          {linked && `${shortDate(o.date)}, `}
          {relativeDay(o.date, today())}
        </p>
        {o.issue && <p className="muted">{ISSUE_TEXT[o.issue]}</p>}
      </div>
      <Amount value={o.amount} currency={s.currency} signed={s.kind === "income"} />
      <div className="row-actions">
        <ConfirmButton schedule={s} occurrence={o} />
        <SkipButton schedule={s} date={o.date} />
      </div>
    </li>
  );
}

/** What went up, and what the bank charged differently. */
export function Notices({ schedules }: { schedules: Schedule[] }) {
  const list = schedules.filter((s) => s.increase || s.mismatch);
  if (!list.length) return null;
  return (
    <div className="notices">
      {list.map((s) => (
        <div key={s.id}>
          {s.increase && (
            <p>
              <Link href={schedulePath(s.id)}>{s.name}</Link> {s.increase.from > today() ? "sube" : "subió"} de <Amount value={s.increase.previous} currency={s.currency} /> a{" "}
              <strong><Amount value={s.increase.amount} currency={s.currency} /></strong> desde el {shortDate(s.increase.from)}, un {percentUp(s.increase.previous, s.increase.amount)}&nbsp;% más.
            </p>
          )}
          {s.mismatch && <MismatchNotice schedule={s} mismatch={s.mismatch} />}
        </div>
      ))}
    </div>
  );
}

function MismatchNotice({ schedule: s, mismatch: m }: { schedule: Schedule; mismatch: NonNullable<Schedule["mismatch"]> }) {
  const { resolve, pending } = useResolve(s, m.date);
  return (
    <>
      <p>
        El banco cobró <strong><Amount value={m.charged.amount} currency={s.currency} /></strong> por <Link href={schedulePath(s.id)}>{s.name}</Link> el {shortDate(m.charged.date)}, y aquí quedó registrado{" "}
        <Amount value={m.recorded} currency={s.currency} />. Están los dos.
      </p>
      <button type="button" className="button" disabled={pending} onClick={() => resolve({ action: "link", transaction_id: m.charged.transaction_id, update_price: true })}>
        Dejar solo el del banco
      </button>
    </>
  );
}

/** Something to pay or receive on a date. */
export function AgendaRow({ item: i, schedule, showDate = false }: { item: CalendarItem; schedule: Schedule | undefined; showDate?: boolean }) {
  const { data: accounts = [] } = useAccounts();
  const now = today();
  const notes = [
    showDate && i.status !== "recorded" && `${shortDate(i.date)}, ${relativeDay(i.date, now)}`,
    i.source === "card" && (i.status === "due" && i.date < now ? "Pago vencido" : i.estimated ? "Pago mínimo estimado" : "Pago mínimo"),
    i.source === "cdt" && (i.status === "due" ? "CDT: ya debió llegar" : "Paga tu CDT"),
    i.source === "loan" && (i.date < now ? "Préstamo: ya pasó su fecha" : "Último día del préstamo"),
    i.source === "schedule" && i.status === "due" && "Por confirmar",
    i.status === "recorded" && "Registrado",
    i.on_card && `Se carga a ${accounts.find((a) => a.id === schedule?.account_id)?.name ?? "la tarjeta"}`,
    i.source === "schedule" && i.kind === "transfer" && "Transferencia",
  ].filter(Boolean);
  const occurrence = i.status === "due" && schedule?.pending.find((o) => o.date === i.date);
  return (
    <li className="agenda-row">
      <div>
        <Link href={itemPath(i)}>{i.name}</Link>
        <p className={i.source === "card" && i.status === "due" && i.date < now ? "error" : "muted"}>{notes.join(". ")}</p>
      </div>
      <Amount value={i.amount} currency={i.currency} signed={i.flow === "receive"} />
      {schedule && occurrence && (
        <div className="row-actions">
          <ConfirmButton schedule={schedule} occurrence={occurrence} />
        </div>
      )}
    </li>
  );
}
