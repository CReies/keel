import { useId, type ReactNode } from "react";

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
