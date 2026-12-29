import { useState } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { useLocalServices, useSaveLocalServices } from "../facades/banker.ts";
import { hostOf } from "../model/setup.ts";
import { tr } from "../../../shared/language/tr.ts";

type Props = { urls: string[]; admin: boolean; value: string; error: string | undefined; onPick: (url: string) => void };

/** Which model of the network is used. The administrator says which ones there are. */
export function LocalServices({ urls, admin, value, error, onPick }: Props) {
  return (
    <>
      {urls.length > 0 ? (
        <Field label={tr("Dirección del modelo")} error={error}>
          {(a) => (
            <select {...a} value={value} onChange={(e) => onPick(e.target.value)}>
              {!urls.includes(value) && <option value={value}>{value || tr("Elige una")}</option>}
              {urls.map((u) => (
                <option key={u} value={u}>{u}</option>
              ))}
            </select>
          )}
        </Field>
      ) : (
        <p className={error ? "error" : "muted"} role={error ? "alert" : undefined}>{admin ? tr("Agrega la dirección del equipo donde corre el modelo.") : tr("Todavía no hay modelos locales. Los agrega quien administra este Keel.")}</p>
      )}
      {admin && <Added onPick={onPick} isFirst={urls.length === 0} />}
    </>
  );
}

/** It is inside the form of the Banker: it is saved on its own, with its own buttons. */
function Added({ isFirst, onPick }: { isFirst: boolean; onPick: (url: string) => void }) {
  const list = useLocalServices().data?.urls;
  const save = useSaveLocalServices();
  const [url, setUrl] = useState("");
  if (!list) return null;
  function add() {
    if (!url.trim()) return;
    save.mutate({ urls: [...list!, url.trim()] }, {
      onSuccess(saved) {
        setUrl("");
        const added = saved.urls.find((u) => !list!.includes(u));
        if (added) onPick(added);
      },
    });
  }
  return (
    <details open={isFirst || save.isError}>
      <summary>{tr("Direcciones de modelos locales")}</summary>
      <p className="muted">{tr("Las que agregues las puede usar cualquier persona de este Keel.")}</p>
      {list.map((u) => (
        <div key={u} className="actions">
          <span className="wrap">{u}</span>
          <button type="button" className="button quiet" aria-label={tr("Quitar {hostOf}", { hostOf: hostOf(u) })} disabled={save.isPending} onClick={() => save.mutate({ urls: list.filter((x) => x !== u) })}>
            {tr("Quitar")}
          </button>
        </div>
      ))}
      <Field label={tr("Nueva dirección")} error={save.isError ? messageOf(save.error) : undefined} help={tr("Solo de tu red. Por ejemplo, http://192.168.1.5:11434 si usas Ollama.")}>
        {(a) => (
          <input
            {...a} type="url" value={url} placeholder={tr("http://")} maxLength={200} autoComplete="off" spellCheck={false}
            onChange={(e) => setUrl(e.target.value)}
            onKeyDown={(e) => {
              if (e.key !== "Enter") return;
              e.preventDefault();
              add();
            }}
          />
        )}
      </Field>
      <button type="button" className="button" disabled={save.isPending} onClick={add}>
        {tr("Agregar dirección")}
      </button>
    </details>
  );
}
