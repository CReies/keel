import { useState } from "react";
import { followOthers, useLook } from "../offline/look.ts";
import { tick } from "../shared/haptics.ts";
import { outfits, worn, type Outfit } from "../shared/look.ts";
import { Sheet } from "../shared/Sheet.tsx";
import { MODES, setAmountVisibility, setMode, useAmountVisibility, useMode, useShownMode } from "../shared/store.ts";
import { LookEditor } from "./LookSheet.tsx";
import { MiniScreen } from "./MiniScreen.tsx";

export const MODE_NAME = { system: "Automático", light: "Claro", dark: "Oscuro" };

export function Appearance() {
  const mode = useMode();
  const hidden = useAmountVisibility() === "hidden";
  return (
    <>
      <Themes />
      <section>
        <fieldset className="segment">
          <legend>Modo</legend>
          {MODES.map((m) => (
            <label key={m}>
              <input
                type="radio"
                name="mode"
                checked={mode === m}
                onChange={() => {
                  tick();
                  setMode(m);
                }}
              />
              <span>{MODE_NAME[m]}</span>
            </label>
          ))}
        </fieldset>
        <label className="check">
          <input
            type="checkbox"
            checked={hidden}
            onChange={(e) => {
              tick();
              setAmountVisibility(e.target.checked ? "hidden" : "visible");
            }}
          />
          Ocultar los montos
        </label>
        <p className="muted">El modo y los montos ocultos son solo de este dispositivo.</p>
      </section>
    </>
  );
}

function Themes() {
  const look = useLook();
  const mode = useShownMode();
  const inUse = worn(look);
  const [open, setOpen] = useState(false);
  // It stays while the sheet leaves. The number starts it over each time.
  const [editing, setEditing] = useState<{ outfit: Outfit; n: number }>();
  return (
    <section>
      <h2>Tema</h2>
      <ul className="gallery">
        {outfits(look).map((o) => (
          <li key={o.id}>
            <button
              type="button"
              className="look"
              aria-current={o.id === inUse.id ? "true" : undefined}
              onClick={() => {
                tick();
                setEditing({ outfit: o, n: (editing?.n ?? 0) + 1 });
                setOpen(true);
              }}
            >
              <MiniScreen theme={o.theme} colors={o.colors} mode={mode} />
              <span className="look-name">{o.name}</span>
              <span className="muted">{o.id === inUse.id ? "En uso" : o.mine ? "Tuyo" : "De Keel"}</span>
            </button>
          </li>
        ))}
      </ul>
      <p className="muted">Toca un tema para cambiar sus colores o guardar uno tuyo.</p>
      <label className="check">
        <input
          type="checkbox"
          checked={look.sync}
          onChange={(e) => {
            tick();
            followOthers(e.target.checked);
          }}
        />
        Usar el mismo tema en todos mis dispositivos
      </label>
      <Sheet title={editing?.outfit.name ?? "Tema"} open={open} onClose={() => setOpen(false)}>
        {editing && <LookEditor key={editing.n} outfit={editing.outfit} onDone={() => setOpen(false)} />}
      </Sheet>
    </section>
  );
}
