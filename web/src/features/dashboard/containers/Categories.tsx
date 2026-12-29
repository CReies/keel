import { useEffect, useRef } from "react";
import { useCategories } from "../../categories/facades/categories.ts";
import type { CurrencySummary } from "../../../api/types/dashboard/CurrencySummary";
import type { DateRange } from "../../../api/types/dashboard/DateRange";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useSearch } from "../../../shared/lib/route.ts";
import { createPreference } from "../../../shared/lib/device/preference.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { breakdown, percentText, readInside, withInside, type Part } from "../model/breakdown.ts";
import { Bars, Pie, Table } from "./Charts.tsx";
import { tr } from "../../../shared/language/tr.ts";

const VIEWS = ["bars", "pie"] as const;
const VIEW_NAME = { bars: tr("Barras"), pie: tr("Torta") };
const [useView, setView] = createPreference("keel-categories", VIEWS, () => {});
/** How much each category weighs in what was spent, as bars or as a pie. */
export function Categories({ m, period }: { m: CurrencySummary; period: DateRange }) {
  const { data: categories = [], isPending } = useCategories();
  const view = useView();
  const search = useSearch();
  const asked = readInside(search);
  const here = `/${search}`;
  const id = asked?.currency === m.currency ? asked.id : null;
  const group = id && categories.find((c) => c.id === id && !c.parent_id);
  const top = breakdown(m.categories, categories);
  const shown = group ? breakdown(m.categories, categories, group.id) : top;
  const own = group ? [...top.parts, ...top.refunds].find((p) => p.id === group.id) : undefined;

  // What was touched to get here is gone: whoever uses a keyboard continues from the title.
  const title = useRef<HTMLHeadingElement>(null);
  const last = useRef(id);
  useEffect(() => {
    if (last.current === id) return;
    last.current = id;
    title.current?.focus({ preventScroll: true });
    title.current?.scrollIntoView({ block: "nearest" });
  }, [id]);

  if (isPending || (!top.parts.length && !top.refunds.length)) return null;
  const pathOf = (p: Part) =>
    p.opens
      ? withInside(here, { currency: m.currency, id: p.id! })
      : transactionsPath(p.id ? { category_id: p.id, ...(p.direct && { direct: "true" }), ...period } : { category_id: "none", kind: "expense", ...period });
  const list = { b: shown, currency: m.currency, pathOf };
  return (
    <section className="by-category">
      {group && (
        <Link className="back" href={withInside(here, null)} stay>
          {tr("Todas las categorías")}
        </Link>
      )}
      <header className="head">
        <h3 ref={title} tabIndex={-1}>
          {group ? group.name : tr("Por categoría")}
        </h3>
        {shown.parts.length > 0 && (
          <fieldset className="segment">
            <legend className="sr-only">{tr("Ver como")}</legend>
            {VIEWS.map((v) => (
              <label key={v}>
                <input type="radio" name={`view-${m.currency}`} checked={view === v} onChange={() => setView(v)} />
                <span>{VIEW_NAME[v]}</span>
              </label>
            ))}
          </fieldset>
        )}
      </header>
      {group && (
        <p className="line inside-total">
          <Link href={transactionsPath({ category_id: group.id, ...period })}>{tr("Ver sus movimientos")}</Link>
          <span>
            <Amount value={own?.total ?? 0} currency={m.currency} />
            {own && own.total > 0 && <span className="muted"> {tr("{percentText} del total", { percentText: percentText(own.percent) })}</span>}
          </span>
        </p>
      )}
      {shown.parts.length > 0 ? view === "bars" ? <Bars key={id} {...list} /> : <Pie key={id} {...list} /> : !shown.refunds.length && <p className="muted">{tr("Sin gastos en estas fechas.")}</p>}
      {shown.refunds.length > 0 && (
        <div className="refunds">
          <p className="muted">{tr("Con más devoluciones que gastos. No entran en los porcentajes.")}</p>
          <ul>
            {shown.refunds.map((p) => (
              <li key={p.id ?? "none"} className="line">
                <Link href={pathOf(p)}>{p.name}</Link>
                <Amount value={p.total} currency={m.currency} />
              </li>
            ))}
          </ul>
        </div>
      )}
      {shown.parts.length > 0 && <Table {...list} />}
    </section>
  );
}
