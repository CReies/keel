import { setAmountVisibility, setTheme, THEMES, useAmountVisibility, useTheme } from "../shared/store.ts";
import { tick } from "../shared/haptics.ts";

export const THEME_NAME = { system: "Automático", light: "Claro", dark: "Oscuro" };

export function Appearance() {
  const theme = useTheme();
  const hidden = useAmountVisibility() === "hidden";
  return (
    <section>
      <fieldset className="segment">
        <legend>Tema</legend>
        {THEMES.map((t) => (
          <label key={t}>
            <input
              type="radio"
              name="theme"
              checked={theme === t}
              onChange={() => {
                tick();
                setTheme(t);
              }}
            />
            <span>{THEME_NAME[t]}</span>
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
      <p className="muted">Se guarda en este dispositivo.</p>
    </section>
  );
}
