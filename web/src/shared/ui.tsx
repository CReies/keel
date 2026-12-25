import { useId, useLayoutEffect, useRef, type ComponentProps, type CSSProperties, type ReactNode } from "react";
import { Corner } from "../adornments/around.tsx";
import { messageOf } from "../api/client.ts";
import type { Category } from "../api/types/Category";
import type { Currency } from "../api/types/Currency";
import type { CategoryKind } from "../api/types/CategoryKind";
import { useAmountVisibility } from "./store.ts";
import { format, parsePasted, formatInput } from "./money.ts";

export function Amount({ value, currency = "COP", signed = false }: { value: number; currency?: Currency; signed?: boolean }) {
  if (useAmountVisibility() === "hidden") {
    return (
      <span className="amount">
        <span aria-hidden="true">•••••</span>
        <span className="sr-only">Monto oculto</span>
      </span>
    );
  }
  return <span className="amount">{format(value, currency, signed)}</span>;
}

/** Leading figure. Fits the width according to its length. */
export function BigFigure({ value, currency, className }: { value: number; currency: Currency; className: string }) {
  return (
    <p className={`big-figure ${className}`} style={{ "--length": format(value, currency).length } as CSSProperties}>
      <Amount value={value} currency={currency} />
      {className === "grand-total" && <Corner />}
    </p>
  );
}

/** Text with its label and error associated. The child receives the attributes that link them. */
export function Field(p: {
  label: string;
  help?: string | undefined;
  error?: string | undefined;
  className?: string;
  children: (a: { id: string; "aria-describedby"?: string; "aria-invalid"?: true }) => ReactNode;
}) {
  const id = useId();
  const note = p.error ?? p.help;
  return (
    <div className={`field ${p.className ?? ""}`}>
      <label htmlFor={id}>{p.label}</label>
      {p.children({ id, ...(note && { "aria-describedby": `${id}-n` }), ...(p.error && { "aria-invalid": true as const }) })}
      {note && (
        <p id={`${id}-n`} className={p.error ? "error" : "help"}>
          {note}
        </p>
      )}
    </div>
  );
}

export function AmountInput({
  value,
  onChange,
  signed = false,
  places = 2,
  ...rest
}: Omit<ComponentProps<"input">, "value" | "onChange"> & {
  value: string;
  onChange: (v: string) => void;
  signed?: boolean;
  /** Units and prices need more than cents. */
  places?: number;
}) {
  const ref = useRef<HTMLInputElement>(null);
  const fromEnd = useRef<number | null>(null);
  // Grouping thousands changes the length: the cursor is kept by counting from the end.
  useLayoutEffect(() => {
    if (fromEnd.current === null || !ref.current) return;
    const p = Math.max(0, ref.current.value.length - fromEnd.current);
    ref.current.setSelectionRange(p, p);
    fromEnd.current = null;
  });
  return (
    <input
      {...rest}
      ref={ref}
      value={value}
      inputMode={signed ? "text" : "decimal"}
      autoComplete="off"
      onChange={(e) => {
        const { value, selectionStart } = e.target;
        const event = e.nativeEvent as InputEvent;
        const cursor = selectionStart ?? value.length;
        fromEnd.current = value.length - cursor;
        let text = value;
        if (event.inputType === "insertFromPaste") text = parsePasted(value, places);
        // Some keyboards only offer the point as decimal separator.
        else if (event.data === ".") text = `${value.slice(0, cursor - 1)},${value.slice(cursor)}`;
        onChange(formatInput(text, signed, places));
      }}
    />
  );
}

/** Each main category has a soft color or an edge, in the themes that have them, and its subcategories share it. */
export function softOf(id: string, categories: Category[]): CSSProperties {
  const main = categories.find((c) => c.id === id)?.parent_id ?? id;
  const place = categories.filter((c) => c.kind === "expense" && !c.parent_id).findIndex((c) => c.id === main);
  return { "--tint": `var(--soft-${Math.max(0, place) % 6})`, "--edge": `var(--tube-${Math.max(0, place) % 4})` } as CSSProperties;
}

export function CategoryOptions({ categories, kind }: { categories: Category[]; kind?: CategoryKind }) {
  const visible = categories.filter((c) => !c.archived && (!kind || c.kind === kind));
  const childrenOf = (id: string) => visible.filter((c) => c.parent_id === id);
  return visible
    .filter((c) => !c.parent_id)
    .map((c) =>
      childrenOf(c.id).length ? (
        <optgroup key={c.id} label={c.name}>
          <option value={c.id}>{c.name} (general)</option>
          {childrenOf(c.id).map((h) => (
            <option key={h.id} value={h.id}>
              {h.name}
            </option>
          ))}
        </optgroup>
      ) : (
        <option key={c.id} value={c.id}>
          {c.name}
        </option>
      ),
    );
}

export function Failure({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <div className="empty" role="alert">
      <p>{messageOf(error)}</p>
      <button type="button" className="button" onClick={onRetry}>
        Reintentar
      </button>
    </div>
  );
}

export const Loading = () => (
  <p className="loading" role="status">
    Cargando…
  </p>
);
