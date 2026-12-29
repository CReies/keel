import { useState, type FormEvent } from "react";
import type { Plugin } from "../../../api/types/plugins/Plugin";
import type { PluginKey as Key } from "../../../api/types/plugins/PluginKey";
import { messageOf } from "../../../shared/lib/errors.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { useSavePluginKey } from "../facades/plugins.ts";
import { tr } from "../../../shared/language/tr.ts";

/** The key that the site of a plugin asks for. Once saved, nobody sees it again. */
export function PluginKey({ plugin, value }: { plugin: Plugin; value: Key }) {
  const save = useSavePluginKey(plugin.id);
  const [writing, setWriting] = useState(false);
  const [key, setKey] = useState("");
  const send = (next: string) =>
    save.mutate(next, {
      onSuccess() {
        setWriting(false);
        setKey("");
        notify(next ? tr("Clave guardada") : tr("Clave borrada"));
      },
      ...(!next && { onError: notifyError }),
    });
  function submit(e: FormEvent) {
    e.preventDefault();
    if (key.trim()) send(key.trim());
  }
  if (value.state === "saved" && !writing) {
    return (
      <div>
        <p>{tr("{label}: guardada y cifrada.", { label: value.label })}</p>
        <div className="actions">
          <button type="button" className="button quiet" onClick={() => setWriting(true)}>
            {tr("Cambiar la clave")}
          </button>
          <button type="button" className="button quiet" disabled={save.isPending} onClick={() => send("")}>
            {tr("Borrarla")}
          </button>
        </div>
      </div>
    );
  }
  return (
    <form onSubmit={submit}>
      <Field
        label={value.label}
        help={[value.state === "unreadable" && tr("La que había no se puede leer: escríbela otra vez."), tr("Es la clave que te da el sitio. Se guarda cifrada y el plugin no la ve.")].filter(Boolean).join(" ")}
        error={save.isError && save.variables ? messageOf(save.error) : undefined}
      >
        {(a) => <input {...a} type="password" autoComplete="off" maxLength={500} value={key} onChange={(e) => setKey(e.target.value)} />}
      </Field>
      <div className="actions">
        <button className="button" disabled={save.isPending || !key.trim()}>
          {save.isPending ? tr("Guardando…") : tr("Guardar la clave")}
        </button>
      </div>
    </form>
  );
}
