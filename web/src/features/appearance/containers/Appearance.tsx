import { useState } from "react";
import { adorn, followOthers, useLook } from "../facades/look.ts";
import { tick } from "../../../shared/lib/device/haptics.ts";
import { seasonOf } from "../model/calendar.ts";
import { today } from "../../../shared/lib/dates.ts";
import { isAdorned, outfits, sceneOf, worn, type Outfit } from "../model/look.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { MODES, setEffects, setMode, useEffects, useMode, useShownMode } from "../facades/preferences.ts";
import { setAmountVisibility, useAmountVisibility } from "../../../shared/lib/money/amounts.ts";
import { useStill } from "../../../shared/lib/device/media.ts";
import { SCENE_NAME } from "../model/themes.ts";
import { LookEditor } from "./LookSheet.tsx";
import { MiniScreen } from "./MiniScreen.tsx";
import { tr } from "../../../shared/language/tr.ts";

export const MODE_NAME = { system: tr("Automático"), light: tr("Claro"), dark: tr("Oscuro") };

export function Appearance() {
  const mode = useMode();
  const hidden = useAmountVisibility() === "hidden";
  return (
    <>
      <Themes />
      <Adornments />
      <section>
        <fieldset className="segment">
          <legend>{tr("Modo")}</legend>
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
          {tr("Ocultar los montos")}
        </label>
        <p className="muted">{tr("El modo y los montos ocultos son solo de este dispositivo.")}</p>
      </section>
    </>
  );
}

function Adornments() {
  const adorned = isAdorned(useLook());
  const effects = useEffects();
  const still = useStill();
  return (
    <section>
      <h2>{tr("Adornos y efectos")}</h2>
      <label className="check">
        <input
          type="checkbox"
          checked={adorned}
          onChange={(e) => {
            tick();
            adorn(e.target.checked);
          }}
        />
        {tr("Adornos de temporada en cualquier tema")}
      </label>
      <p className="muted">{tr("Ahora, {value}. El tema Estaciones ya los trae.", { value: tr(SCENE_NAME[seasonOf(today()).scene]) })}</p>
      <label className="check">
        <input
          type="checkbox"
          checked={effects === "on" && !still}
          disabled={still}
          onChange={(e) => {
            tick();
            setEffects(e.target.checked ? "on" : "off");
          }}
        />
        {tr("Efectos en movimiento")}
      </label>
      <p className="muted">{still ? tr("Este dispositivo pide menos animaciones: los efectos están apagados.") : tr("Lo que cae, brilla o se mece. Solo en este dispositivo.")}</p>
    </section>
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
      <h2>{tr("Tema")}</h2>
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
              <MiniScreen theme={o.theme} colors={o.colors} mode={mode} scene={sceneOf(o.theme, isAdorned(look))} />
              <span className="look-name">{o.name}</span>
              <span className="muted">{o.id === inUse.id ? tr("En uso") : o.mine ? tr("Tuyo") : tr("De Keel")}</span>
            </button>
          </li>
        ))}
      </ul>
      <p className="muted">{tr("Toca un tema para cambiar sus colores o guardar uno tuyo.")}</p>
      <label className="check">
        <input
          type="checkbox"
          checked={look.sync}
          onChange={(e) => {
            tick();
            followOthers(e.target.checked);
          }}
        />
        {tr("Usar el mismo tema en todos mis dispositivos")}
      </label>
      <Sheet title={editing?.outfit.name ?? tr("Tema")} open={open} onClose={() => setOpen(false)}>
        {editing && <LookEditor key={editing.n} outfit={editing.outfit} onDone={() => setOpen(false)} />}
      </Sheet>
    </section>
  );
}
