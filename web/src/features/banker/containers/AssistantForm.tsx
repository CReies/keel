import { PriceFields, VoiceFields } from "../ui/PriceFields.tsx";
import { LocalServices } from "./LocalServices.tsx";
import { Permission } from "../ui/Permission.tsx";
import { useAssistantForm } from "../facades/assistantForm.ts";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { KeyState } from "../../../api/types/banker/KeyState";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { CHOICE_NAME, hostOf, type Choice } from "../model/setup.ts";
import { tr } from "../../../shared/language/tr.ts";

const KEEP = [
  ["", tr("Siempre")],
  ["365", tr("Un año")],
  ["90", tr("90 días")],
  ["30", tr("30 días")],
] as const;

export function Form({ s, admin }: { s: AssistantStatus; admin: boolean }) {
  const {
    choice, local, home, voiceLocal, url, setUrl, model, key, setKey,
    reads, setReads, prices, setPrices, listens, setListens,
    voice, setVoice, voiceKey, setVoiceKey, limit, setLimit,
    keep, setKeep, accepted, setAccepted, save, known,
    choose, chooseModel, keyState, voiceState, sameService, shown,
    onSubmit,
  } = useAssistantForm(s);
  function saved(state: KeyState) {
    if (state === "saved") return tr("Ya hay una guardada. Escribe otra solo para cambiarla.");
    if (state === "unreadable") return tr("La clave se guardó en otra instalación: escríbela de nuevo.");
  }
  const secret = { type: "password", autoComplete: "off", spellCheck: false, maxLength: 500 } as const;
  return (
    <form className="form banker-settings" onSubmit={onSubmit} noValidate>
      <Field label={tr("Proveedor")}>
        {(a) => (
          <select {...a} value={choice} onChange={(e) => choose(e.target.value as Choice)}>
            {(Object.keys(CHOICE_NAME) as Choice[]).map((p) => (
              <option key={p} value={p}>
                {CHOICE_NAME[p]}
              </option>
            ))}
          </select>
        )}
      </Field>
      {local && <LocalServices urls={s.local} admin={admin} value={url} error={shown.url} onPick={setUrl} />}
      {choice === "compatible" && (
        <Field label={tr("Dirección del servicio")} error={shown.url} help={tr("Solo se admiten los proveedores de la lista. Quien administra Keel puede agregar otros.")}>
          {(a) => <input {...a} type="url" value={url} list="services" placeholder={tr("https://")} autoComplete="off" onChange={(e) => setUrl(e.target.value)} />}
        </Field>
      )}
      <datalist id="services">
        {s.allowed.map((o) => (
          <option key={o} value={o}>{o}</option>
        ))}
      </datalist>
      <Field label={tr("Modelo")} error={shown.model}>
        {(a) => <input {...a} value={model} list="models" maxLength={100} autoComplete="off" spellCheck={false} onChange={(e) => chooseModel(e.target.value)} />}
      </Field>
      <datalist id="models">
        {known.map((m) => (
          <option key={m.model} value={m.model}>{m.model}</option>
        ))}
      </datalist>
      <Field
        label={local ? tr("Clave, si la pide") : tr("Clave")}
        error={shown.key}
        help={saved(keyState) ?? (local ? tr("La mayoría de los modelos locales no usa clave.") : tr("La creas en la página de tu proveedor. Se guarda cifrada y no se vuelve a mostrar."))}
      >
        {(a) => <input {...a} {...secret} value={key} onChange={(e) => setKey(e.target.value)} />}
      </Field>
      <label className="check">
        <input type="checkbox" checked={reads} onChange={(e) => setReads(e.target.checked)} />
        {tr("El modelo entiende fotos")}
      </label>
      <label className="check">
        <input type="checkbox" checked={listens} onChange={(e) => setListens(e.target.checked)} />
        {tr("Usar notas de voz")}
      </label>
      {listens && !sameService && !voiceLocal && (
        <Field label={tr("Clave para la voz, de {hostOf}", { hostOf: hostOf(voice.url) })} error={shown.voiceKey} help={saved(voiceState) ?? tr("Este proveedor no convierte audio en texto: eso lo hace otro servicio, con su propia clave.")}>
          {(a) => <input {...a} {...secret} value={voiceKey} onChange={(e) => setVoiceKey(e.target.value)} />}
        </Field>
      )}
      <div className="pair">
        {!home && <Field label={tr("Tope al mes, en dólares")} error={shown.limit} help={tr("Al llegar, tú decides si sigues.")}>
          {(a) => <input {...a} value={limit} inputMode="decimal" autoComplete="off" onChange={(e) => setLimit(e.target.value)} />}
        </Field>}
        <Field label={tr("Guardar las conversaciones")}>
          {(a) => (
            <select {...a} value={keep} onChange={(e) => setKeep(e.target.value)}>
              {!KEEP.some(([v]) => v === keep) && <option value={keep}>{tr("{keep} días", { keep })}</option>}
              {KEEP.map(([v, name]) => (
                <option key={v} value={v}>
                  {name}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      {local ? (
        listens && <VoiceFields voice={voice} onVoice={setVoice} free={voiceLocal} error={shown.prices} />
      ) : (
        <PriceFields prices={prices} onPrices={setPrices} voice={voice} onVoice={setVoice} listens={listens} error={shown.prices} />
      )}
      <Permission to={[...(local ? [] : [hostOf(url)]), ...(listens && !sameService && !voiceLocal ? [hostOf(voice.url)] : [])]} onlyVoice={local} accepted={accepted} error={shown.accepted} onAccept={setAccepted} />
      <div className="actions">
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? tr("Guardando…") : tr("Guardar")}
        </button>
      </div>
      {save.isError && (
        <p className="error" role="alert">
          {messageOf(save.error)}
        </p>
      )}
    </form>
  );
}

