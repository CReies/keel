import { useState, type FormEvent } from "react";
import { changeLook, useLook } from "../facades/look.ts";
import { done, tick } from "../../../shared/lib/device/haptics.ts";
import { newId } from "../../../shared/lib/id.ts";
import { ACTIVE, isAdorned, isSame, MAX_MINE, outfits, paletteOf, sceneOf, worn, type Outfit } from "../model/look.ts";
import { useShownMode } from "../facades/preferences.ts";
import { SCENE_NAME, type Colors, type Mode } from "../model/themes.ts";
import { looksLikeAlert, wasAdjusted } from "../model/tint.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { ColorChoice } from "./ColorChoice.tsx";
import { MiniScreen } from "./MiniScreen.tsx";
import { tr } from "../../../shared/language/tr.ts";

const MODE_NAME: Record<Mode, string> = { light: tr("Claro"), dark: tr("Oscuro") };

/** Everything is tried here first: nothing changes in Keel until it is used or saved. */
export function LookEditor({ outfit, onDone }: { outfit: Outfit; onDone: () => void }) {
  const look = useLook();
  const mode = useShownMode();
  const [colors, setColors] = useState(outfit.colors);
  const [name, setName] = useState(outfit.name);
  const [saving, setSaving] = useState(false);
  const [mine, setMine] = useState("");
  const { theme } = outfit;
  const p = paletteOf(theme, colors, mode);
  const scene = sceneOf(theme, isAdorned(look));
  const isWorn = worn(look).id === outfit.id;
  const changed = !isSame(colors, outfit.colors) || (outfit.mine && name.trim() !== outfit.name);
  const plain = isSame(colors, {});
  const full = outfits(look).filter((o) => o.mine).length >= MAX_MINE;

  const set = (part: keyof Colors) => (v: string | undefined) => {
    const next = { ...colors };
    if (v) next[part] = v;
    else delete next[part];
    setColors(next);
  };
  const adjusted = (part: keyof Colors, used: string) =>
    wasAdjusted(colors[part], used) ? tr("Lo ajustamos para que se lea bien en modo {name}.", { name: MODE_NAME[mode].toLowerCase() }) : undefined;

  const alarming = colors.accent && looksLikeAlert(p) ? tr("Se parece al rojo de las alertas. Puedes usarlo, pero será más difícil distinguirlas.") : undefined;

  function use(e: FormEvent) {
    e.preventDefault();
    if (outfit.mine && !name.trim()) return;
    done();
    changeLook({
      ...(changed && { [outfit.id]: { theme: theme.id, ...(outfit.mine && { name: name.trim() }), ...colors } }),
      ...(!isWorn && { [ACTIVE]: { theme: outfit.id } }),
    });
    onDone();
  }
  function saveAs(e: FormEvent) {
    e.preventDefault();
    if (!mine.trim()) return;
    done();
    const id = newId();
    changeLook({ [id]: { theme: theme.id, name: mine.trim(), ...colors }, [ACTIVE]: { theme: id } });
    onDone();
    notify(tr("«{name}» quedó en tus temas", { name: mine.trim() }));
  }
  function remove() {
    tick();
    const back = { theme: theme.id, name: outfit.name, ...outfit.colors };
    changeLook({ [outfit.id]: null, ...(isWorn && { [ACTIVE]: { theme: theme.id } }) });
    onDone();
    notify(tr("Eliminaste «{name}»", { name: outfit.name }), async () => changeLook({ [outfit.id]: back, ...(isWorn && { [ACTIVE]: { theme: outfit.id } }) }));
  }

  return (
    <>
      <div className="mini-pair">
        {(["light", "dark"] as const).map((m) => (
          <figure key={m}>
            <MiniScreen theme={theme} colors={colors} mode={m} scene={scene} />
            <figcaption className="muted">{MODE_NAME[m]}</figcaption>
          </figure>
        ))}
      </div>
      <form className="form" onSubmit={use}>
        {theme.season && scene && <p className="muted">{tr("Cambia sola con la fecha: ahora es {value}.", { value: tr(SCENE_NAME[scene]) })}</p>}
        {outfit.mine && (
          <Field label={tr("Nombre")} error={name.trim() ? undefined : tr("Ponle un nombre.")}>
            {(a) => <input {...a} value={name} maxLength={40} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
          </Field>
        )}
        <ColorChoice part="accent" label={tr("Acento")} value={colors.accent} own={theme[mode].accent} used={p.accent} note={[adjusted("accent", p.accent), alarming].filter(Boolean).join(" ") || undefined} onChange={set("accent")} />
        <ColorChoice part="paper" label={tr("Fondo")} value={colors.paper} own={theme[mode].paper} used={p.paper} note={adjusted("paper", p.paper)} onChange={set("paper")} />
        <ColorChoice part="chart" label={tr("Gráficos")} value={colors.chart} own={theme[mode].bar} used={p.bar} note={adjusted("chart", p.bar)} onChange={set("chart")} />
        <p className="muted">{tr("Los colores de ingresos, gastos y alertas no cambian, para que siempre digan lo mismo.")}</p>
        <div className="actions">
          {!plain && (
            <button type="button" className="button" onClick={() => { tick(); setColors({}); }}>
              {tr("Restablecer")}
            </button>
          )}
          {!plain && !saving && !full && (
            <button type="button" className="button" onClick={() => { tick(); setSaving(true); }}>
              {outfit.mine ? tr("Guardar como otro") : tr("Guardar como tema mío")}
            </button>
          )}
          {outfit.mine && (
            <button type="button" className="button danger" onClick={remove}>
              {tr("Eliminar")}
            </button>
          )}
        </div>
        {!saving && (
          <footer className="sheet-foot">
            <button className="button strong" disabled={isWorn && !changed}>
              {!isWorn ? tr("Usar este tema") : changed ? tr("Guardar") : tr("En uso")}
            </button>
          </footer>
        )}
      </form>
      {saving && (
        <form className="form" onSubmit={saveAs}>
          <Field label={tr("Nombre del tema")}>
            {(a) => <input {...a} value={mine} maxLength={40} autoFocus autoComplete="off" placeholder={tr("Mi tema")} onChange={(e) => setMine(e.target.value)} />}
          </Field>
          <footer className="sheet-foot">
            <button type="button" className="button" onClick={() => setSaving(false)}>
              {tr("Cancelar")}
            </button>
            <button className="button strong" disabled={!mine.trim()}>
              {tr("Guardar y usar")}
            </button>
          </footer>
        </form>
      )}
    </>
  );
}
