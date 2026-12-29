import { useId, useState, type CSSProperties } from "react";
import { tick } from "../../../shared/lib/device/haptics.ts";
import { Icon, PENCIL } from "../../../shared/ui/elements/Icon.tsx";
import { useShownMode } from "../facades/preferences.ts";
import { SUGGESTIONS, type Colors } from "../model/themes.ts";
import { hexOf, isHex, lchOf } from "../model/tint.ts";
import { tr } from "../../../shared/language/tr.ts";

/** One of the colors of a theme: its own, one of those suggested, or any. */
export function ColorChoice(p: {
  part: keyof Colors;
  label: string;
  value: string | undefined;
  /** The one of the theme. */
  own: string;
  /** The one that ends up being used. */
  used: string;
  note: string | undefined;
  onChange: (v: string | undefined) => void;
}) {
  const id = useId();
  const mode = useShownMode();
  const free = p.value !== undefined && isHex(p.value);
  const options = [{ value: undefined, name: tr("Del tema"), color: p.own }, ...SUGGESTIONS[p.part].map((s) => ({ value: s.id, name: tr(s.name), color: s[mode] }))];
  const chosen = free ? tr("Otro color") : (options.find((o) => o.value === p.value)?.name ?? tr("Del tema"));
  const choose = (v: string | undefined) => {
    tick();
    p.onChange(v);
  };
  return (
    <fieldset className="color-choice">
      <legend>
        {p.label} <span className="muted">{chosen}</span>
      </legend>
      <div className="swatches">
        {options.map((o) => (
          <label key={o.name} style={{ "--mark": o.color } as CSSProperties}>
            <input type="radio" name={id} checked={!free && o.name === chosen} onChange={() => choose(o.value)} />
            <span className="sr-only">{o.name}</span>
          </label>
        ))}
        <label className="any" style={{ "--mark": free ? p.value : "transparent" } as CSSProperties}>
          <input type="radio" name={id} checked={free} onChange={() => choose(p.used)} />
          <span className="sr-only">{tr("Otro color")}</span>
          <Icon d={PENCIL} size={18} />
        </label>
      </div>
      {free && <AnyColor label={p.label} value={p.value!} onChange={p.onChange} />}
      {p.note && (
        <p className="help" role="status">
          {p.note}
        </p>
      )}
    </fieldset>
  );
}

const MOST = 0.3;
const HUES = Array.from({ length: 13 }, (_, i) => i * 30);

/** By how it is seen, and not by what the screen mixes: moving one does not change the others. */
function AnyColor({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  // Gray has no hue: it is remembered here, for when the color comes back.
  const [lch, setLch] = useState(() => lchOf(value));
  const [code, setCode] = useState(value);
  const [lightness, chroma, hue] = lch;
  function move(next: readonly [number, number, number]) {
    const hex = hexOf(next);
    setLch(next);
    setCode(hex);
    onChange(hex);
  }
  function write(text: string) {
    setCode(text);
    const hex = `#${text.trim().replace(/^#/, "").toLowerCase()}`;
    if (!isHex(hex)) return;
    setLch(lchOf(hex));
    onChange(hex);
  }
  const from = (list: string[]) => ({ "--colors": list.join(", ") }) as CSSProperties;
  const slider = (name: string, at: number, colors: string[], set: (v: number) => void) => (
    <label className="slider">
      <span>{name}</span>
      <input type="range" min={0} max={100} step={0.5} value={at} aria-label={tr("{name} de {name2}", { name, name2: label.toLowerCase() })} style={from(colors)} onChange={(e) => set(Number(e.target.value))} />
    </label>
  );
  return (
    <div className="any-color">
      {slider(tr("Tono"), hue / 3.6, HUES.map((h) => hexOf([0.68, 0.17, h])), (v) => move([lightness, chroma, v * 3.6]))}
      {slider(tr("Intensidad"), (Math.min(chroma, MOST) / MOST) * 100, [0, 0.5, 1].map((x) => hexOf([lightness, x * MOST, hue])), (v) => move([lightness, (v / 100) * MOST, hue]))}
      {slider(tr("Claridad"), lightness * 100, [0, 0.25, 0.5, 0.75, 1].map((x) => hexOf([x, chroma, hue])), (v) => move([v / 100, chroma, hue]))}
      <label className="color-code">
        <span>{tr("Código")}</span>
        <input type="text" value={code} maxLength={7} autoCapitalize="none" autoComplete="off" spellCheck={false} aria-label={tr("Código de {name}", { name: label.toLowerCase() })} onChange={(e) => write(e.target.value)} />
      </label>
    </div>
  );
}
