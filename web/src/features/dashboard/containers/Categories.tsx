import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { useCategories } from "../../categories/facades/categories.ts";
import type { CurrencySummary } from "../../../api/types/CurrencySummary";
import type { DateRange } from "../../../api/types/DateRange";
import { useStyle } from "../../appearance/facades/look.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useSearch } from "../../../shared/lib/route.ts";
import { createPreference } from "../../../shared/lib/preference.ts";
import { Amount } from "../../../shared/ui/elements/Amount.tsx";
import { transactionsPath } from "../../transactions/model/transactions.ts";
import { arcOf, breakdown, DOTS, dotOf, dotsOf, percentText, readInside, ringOf, slicePath, slicesOf, spread, withInside, type Breakdown, type Part, type Slice } from "../model/breakdown.ts";

const VIEWS = ["bars", "pie"] as const;
const VIEW_NAME = { bars: "Barras", pie: "Torta" };
const [useView, setView] = createPreference("keel-categories", VIEWS, () => {});

const SHOWN = 7;
type Currency = CurrencySummary["currency"];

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
          Todas las categorías
        </Link>
      )}
      <header className="head">
        <h3 ref={title} tabIndex={-1}>
          {group ? group.name : "Por categoría"}
        </h3>
        {shown.parts.length > 0 && (
          <fieldset className="segment">
            <legend className="sr-only">Ver como</legend>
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
          <Link href={transactionsPath({ category_id: group.id, ...period })}>Ver sus movimientos</Link>
          <span>
            <Amount value={own?.total ?? 0} currency={m.currency} />
            {own && own.total > 0 && <span className="muted"> {percentText(own.percent)} del total</span>}
          </span>
        </p>
      )}
      {shown.parts.length > 0 ? view === "bars" ? <Bars key={id} {...list} /> : <Pie key={id} {...list} /> : !shown.refunds.length && <p className="muted">Sin gastos en estas fechas.</p>}
      {shown.refunds.length > 0 && (
        <div className="refunds">
          <p className="muted">Con más devoluciones que gastos. No entran en los porcentajes.</p>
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

type ListProps = { b: Breakdown; currency: Currency; pathOf: (p: Part) => string };

/** Going inside keeps the place on the page; its transactions are another page. */
const PartLink = ({ part, pathOf, ...rest }: { part: Part; pathOf: ListProps["pathOf"]; className: string; children: ReactNode }) => <Link {...rest} href={pathOf(part)} stay={part.opens} />;

const Name = ({ part }: { part: Part }) => (
  <span className={part.opens ? "name opens" : "name"}>
    {part.name}
    {part.opens && <span className="sr-only">, ver subcategorías</span>}
  </span>
);

function Figures({ total, percent, currency }: { total: number; percent: number; currency: Currency }) {
  return (
    <span className="shares">
      <span className="percent">{percentText(percent)}</span> <Amount value={total} currency={currency} />
    </span>
  );
}

function Bars({ b: { parts }, currency, pathOf }: ListProps) {
  const [showAll, setShowAll] = useState(false);
  const largest = Math.max(1, ...parts.flatMap((p) => [p.total, p.previous]));
  return (
    <>
      <ul className="bars">
        {(showAll ? parts : parts.slice(0, SHOWN)).map((p) => (
          <li key={p.id ?? "none"}>
            <PartLink className="category-bar" part={p} pathOf={pathOf}>
              <Name part={p} />
              <Figures {...p} currency={currency} />
              <span className="track" aria-hidden="true">
                <span style={{ "--part": `${(p.total / largest) * 100}%` } as CSSProperties} />
              </span>
              {p.previous > 0 && (
                <span className="before muted">
                  antes <Amount value={p.previous} currency={currency} />
                </span>
              )}
            </PartLink>
          </li>
        ))}
      </ul>
      {parts.length > SHOWN && (
        <button type="button" className="button quiet" onClick={() => setShowAll(!showAll)}>
          {showAll ? "Ver menos" : `Ver las ${parts.length} categorías`}
        </button>
      )}
    </>
  );
}

/** A slice this thin has no room for its percentage. */
const LABELED = 7;

function Pie({ b, currency, pathOf }: ListProps) {
  const { kind } = useStyle().chart;
  const slices = kind === "round" || kind === "lit" || kind === "glass" ? spread(slicesOf(b)) : slicesOf(b);
  const [chosen, setChosen] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const picked = slices.find((s) => s.key === chosen);
  const state: StateOf = (s) => (chosen === null ? undefined : chosen === s.key ? "chosen" : "other");
  const reading = (s: Slice) => ({ onPointerEnter: () => setChosen(s.key), onFocus: () => setChosen(s.key), onBlur: () => setChosen(null) });
  // A finger also "leaves" when it is lifted: what it touched stays chosen.
  return (
    <div className="pie" onPointerLeave={(e) => e.pointerType === "mouse" && setChosen(null)}>
      {/* The list has everything the drawing says, and it is what the keyboard goes through. */}
      <svg viewBox="-1.03 -1.03 2.06 2.06" aria-hidden="true">
        {kind === "bars" ? (
          <Slices slices={slices} state={state} onChoose={setChosen} />
        ) : (
          <>
            {kind === "round" ? <Ring slices={slices} state={state} /> : kind === "dots" ? <Dots slices={slices} state={state} /> : <Arcs slices={slices} state={state} layers={LAYERS[kind]} />}
            {/* What is drawn is thin: the whole slice can be touched. */}
            {slices.map((s) => (
              <path key={s.key} d={slicePath(s)} className="slice touch" onPointerEnter={() => setChosen(s.key)} onClick={() => setChosen(s.key)} />
            ))}
            <text className="picked">{picked && percentText(picked.percent)}</text>
          </>
        )}
      </svg>
      <ul>
        {slices.map((s) => {
          const [first] = s.parts;
          const content = (name: ReactNode) => (
            <>
              <span className={`swatch hue-${s.hue ?? "rest"} ${kind === "dots" ? `dotted ${dotOf(s.hue)}` : ""}`} aria-hidden="true" />
              {name}
              <Figures {...s} currency={currency} />
            </>
          );
          return (
            <li key={s.key} data-state={state(s)} {...reading(s)}>
              {s.hue === null ? (
                <>
                  <button type="button" className="slice-row" aria-expanded={open} onClick={() => setOpen(!open)}>
                    {content(<span className="name expands">{s.name}</span>)}
                  </button>
                  {open && (
                    <ul className="rest">
                      {s.parts.map((p) => (
                        <li key={p.id ?? "none"}>
                          <PartLink className="slice-row" part={p} pathOf={pathOf}>
                            <Name part={p} />
                            <Figures {...p} currency={currency} />
                          </PartLink>
                        </li>
                      ))}
                    </ul>
                  )}
                </>
              ) : (
                <PartLink className="slice-row" part={first!} pathOf={pathOf}>
                  {content(<Name part={first!} />)}
                </PartLink>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

type StateOf = (s: Slice) => "chosen" | "other" | undefined;
type DrawnProps = { slices: Slice[]; state: StateOf };

function Slices({ slices, state, onChoose }: DrawnProps & { onChoose: (key: string) => void }) {
  return (
    <>
      {slices.map((s) => (
        <path key={s.key} d={slicePath(s)} className={`slice hue-${s.hue ?? "rest"}`} data-state={state(s)} vectorEffect="non-scaling-stroke" onPointerEnter={() => onChoose(s.key)} onClick={() => onChoose(s.key)} />
      ))}
      {slices.length > 1 &&
        slices
          .filter((s) => s.percent >= LABELED)
          .map((s) => {
            const middle = (s.from + s.to) * Math.PI;
            return (
              <text key={s.key} x={Math.sin(middle) * 0.66} y={-Math.cos(middle) * 0.66} className={s.hue === null ? "on-rest" : undefined}>
                {percentText(s.percent)}
              </text>
            );
          })}
    </>
  );
}

/** Pieces with round ends, apart from each other. */
const Ring = ({ slices, state }: DrawnProps) =>
  slices.map((s) => {
    const { path, width } = ringOf(s, slices.length === 1);
    return <path key={s.key} d={path} className={`slice line hue-${s.hue ?? "rest"}`} style={{ strokeWidth: `${width}px` }} data-state={state(s)} />;
  });

/** Lit, a thin tube over its own light; of glass, a pane with a bright edge. */
const LAYERS = {
  lit: [{ look: "halo", radius: 0.83, width: 0.2 }, { look: "arc", radius: 0.83, width: 0.08 }],
  glass: [{ look: "arc pane", radius: 0.78, width: 0.3 }, { look: "arc", radius: 0.955, width: 0.05 }],
};
const Arcs = ({ slices, state, layers }: DrawnProps & { layers: (typeof LAYERS)["lit"] }) =>
  layers.map(({ look, radius, width }) =>
    slices.map((s) => <path key={look + s.key} d={arcOf(s, radius, slices.length === 1)} className={`slice line ${look} hue-${s.hue ?? "rest"}`} style={{ strokeWidth: `${width}px` }} data-state={state(s)} />),
  );

/** Three rings of dots. */
function Dots({ slices, state }: DrawnProps) {
  const owners = dotsOf(slices);
  return owners.flatMap((s, i) => {
    const turn = ((i + 0.5) / DOTS) * 2 * Math.PI;
    const look = dotOf(s.hue);
    return [0.95, 0.81, 0.67].map((r) => (
      <circle key={`${i} ${r}`} cx={Math.sin(turn) * r} cy={-Math.cos(turn) * r} r={look === "small" ? 0.024 : 0.04} className={`slice dotted ${look} hue-${s.hue ?? "rest"}`} data-state={state(s)} />
    ));
  });
}

function Table({ b: { parts, refunds }, currency }: ListProps) {
  return (
    <details>
      <summary>Ver tabla</summary>
      <div className="data-frame" tabIndex={0} role="region" aria-label="Tabla de las categorías">
        <table className="data">
          <thead>
            <tr>
              <th scope="col">Categoría</th>
              <th scope="col">Parte</th>
              <th scope="col">Gasto</th>
              <th scope="col">Antes</th>
            </tr>
          </thead>
          <tbody>
            {[...parts, ...refunds].map((p) => (
              <tr key={p.id ?? "none"}>
                <th scope="row">{p.name}</th>
                <td>{p.total > 0 ? percentText(p.percent) : "No entra"}</td>
                <td>
                  <Amount value={p.total} currency={currency} />
                </td>
                <td>
                  <Amount value={p.previous} currency={currency} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </details>
  );
}
