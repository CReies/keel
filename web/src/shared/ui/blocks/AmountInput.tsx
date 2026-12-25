import { useLayoutEffect, useRef, type ComponentProps } from "react";
import { formatInput, parsePasted } from "../../lib/money.ts";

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
