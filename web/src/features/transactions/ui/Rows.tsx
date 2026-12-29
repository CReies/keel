import { Day } from "../../../shared/ui/elements/Day.tsx";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { useId, type KeyboardEvent, type MouseEvent } from "react";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { dayName } from "../../../shared/lib/dates.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { type View } from "../model/transactions.ts";
import { tr } from "../../../shared/language/tr.ts";

export interface Row {
  m: Transaction;
  v: View;
}

type ListProps = { rows: Row[]; selected: ReadonlySet<string>; toggle: (id: string) => void; onOpen: (m: Transaction) => void };

type TableProps = ListProps & {
  toggleAll: () => void;
  /** The one that is open beside the list. */
  open: string | undefined;
  /** Opens it beside the list, that keeps the focus. */
  onLook: ((m: Transaction) => void) | undefined;
};

const buttonOf = (row: Element | null) => row?.querySelector<HTMLElement>(".description button");

export function Table({ rows, selected, toggle, toggleAll, open, onOpen, onLook }: TableProps) {
  function onClick(e: MouseEvent, m: Transaction) {
    // With the keyboard it goes into the form.
    if (!onLook || !e.detail) return onOpen(m);
    buttonOf(e.currentTarget.closest("tr"))?.focus();
    onLook(m);
  }
  function onArrow(e: KeyboardEvent<HTMLElement>) {
    const step = { ArrowDown: 1, ArrowUp: -1 }[e.key];
    const row = e.currentTarget.closest("tr");
    if (!step || !row) return;
    e.preventDefault();
    const next = rows[row.sectionRowIndex + step];
    if (!next) return;
    buttonOf(step > 0 ? row.nextElementSibling : row.previousElementSibling)?.focus();
    if (open) onLook?.(next.m);
  }
  return (
    <table className="table">
      <thead>
        <tr>
          <th scope="col" className="mark">
            <input type="checkbox" aria-label={tr("Seleccionar todos los que se ven")} checked={selected.size > 0 && rows.every((f) => selected.has(f.m.id))} onChange={toggleAll} />
          </th>
          <th scope="col">{tr("Fecha")}</th>
          <th scope="col">{tr("Descripción")}</th>
          <th scope="col">{tr("Categoría")}</th>
          <th scope="col">{tr("Cuenta")}</th>
          <th scope="col" className="figure">
            {tr("Monto")}
          </th>
        </tr>
      </thead>
      <tbody>
        {rows.map(({ m, v }) => (
          <tr key={m.id} aria-selected={selected.has(m.id)} aria-current={m.id === open || undefined} onClick={(e) => !getSelection()?.toString() && onClick(e, m)}>
            <td className="mark" onClick={(e) => e.stopPropagation()}>
              <input type="checkbox" aria-label={tr("Seleccionar {title}", { title: v.title })} checked={selected.has(m.id)} onChange={() => toggle(m.id)} />
            </td>
            <td className="date"><Day date={m.date} /></td>
            <td className="description">
              <button
                type="button"
                title={v.title}
                onKeyDown={onArrow}
                onClick={(e) => {
                  e.stopPropagation();
                  onClick(e, m);
                }}
              >
                {v.title}
              </button>
              {m.assistant && <span className="tag">{tr("Banker")}</span>}
              {m.files.length > 0 && <span className="tag">{pluralize(m.files.length, "adjunto")}</span>}
              {m.tags.map((t) => (
                <span key={t} className="tag">
                  {t}
                </span>
              ))}
            </td>
            <td className="muted">{v.category}</td>
            <td className="muted">{v.account}</td>
            <td className={`figure ${v.signed && v.amount > 0 ? "inflow" : ""}`}>
              <Amount value={v.amount} currency={v.currency} signed={v.signed} />
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export function ByDay({ rows, selected, selecting, toggle, onOpen }: ListProps & { selecting: boolean }) {
  const days = Map.groupBy(rows, (f) => f.m.date);
  const base = useId();
  return [...days].map(([date, ofDay]) => (
    <section key={date} className="day" aria-labelledby={base + date}>
      <h2 id={base + date}><Day date={date}>{dayName(date)}</Day></h2>
      <ul>
        {ofDay.map(({ m, v }) => (
          <li key={m.id}>
            <button
              type="button"
              className="row"
              {...(selecting && { role: "checkbox", "aria-checked": selected.has(m.id) })}
              onClick={() => (selecting ? toggle(m.id) : onOpen(m))}
            >
              <span className="row-text">
                <span className="row-title">{v.title}</span>
                <span className="muted">{v.title === v.category ? v.account : `${v.category}, ${v.account}`}
                  {m.assistant && tr(", por el Banker")}
                  {m.files.length > 0 && `, ${pluralize(m.files.length, "adjunto")}`}
                </span>
              </span>
              <span className={v.signed && v.amount > 0 ? "inflow" : ""}>
                <Amount value={v.amount} currency={v.currency} signed={v.signed} />
              </span>
            </button>
          </li>
        ))}
      </ul>
    </section>
  ));
}
