import { useMemo, useRef, useState } from "react";
import type { CompanionPreview } from "../../../api/types/companion/CompanionPreview";
import { messageOf } from "../../../shared/lib/errors.ts";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { Icon } from "../../../shared/ui/elements/Icon.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useAddFriend, usePreviewFriend } from "../facades/friends.ts";
import { FRAMES } from "../model/companions.ts";
import { aboutOf, friendOf, nameOf } from "../model/friends.ts";
import { Mini } from "./Mini.tsx";
import { Stroll } from "./Stroll.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Chosen = { file: File; preview: CompanionPreview };

/** Next to the ones of Keel: whoever has a drawing brings theirs, and sees it before keeping it. */
export function AddCompanion({ onAdded }: { onAdded: (id: string) => void }) {
  const input = useRef<HTMLInputElement>(null);
  const [chosen, setChosen] = useState<Chosen>();
  const [open, setOpen] = useState(false);
  const read = usePreviewFriend();
  function choose(file: File | undefined) {
    if (!file) return;
    const onSuccess = (preview: CompanionPreview) => {
      setChosen({ file, preview });
      setOpen(true);
    };
    read.mutate(file, { onSuccess, onError: notifyError });
  }
  return (
    <>
      <input
        ref={input}
        type="file"
        hidden
        aria-label={tr("Archivo de la mascota")}
        onChange={(e) => {
          choose(e.target.files?.[0]);
          // Choosing the same one again has to be noticed.
          e.target.value = "";
        }}
      />
      <button type="button" className="add-companion" disabled={read.isPending} onClick={() => input.current?.click()}>
        <Icon d="M12 5v14M5 12h14" size={20} />
        {read.isPending ? tr("Leyendo…") : tr("Agregar una tuya")}
      </button>
      <Sheet title={tr("Agregar mascota")} open={open} onClose={() => setOpen(false)}>
        {chosen && (
          <Preview
            {...chosen}
            onCancel={() => setOpen(false)}
            onAdded={(id) => {
              setOpen(false);
              onAdded(id);
            }}
          />
        )}
      </Sheet>
    </>
  );
}

function Preview({ file, preview: { companion, replaces }, onAdded, onCancel }: Chosen & { onAdded: (id: string) => void; onCancel: () => void }) {
  const add = useAddFriend();
  const friend = useMemo(() => friendOf(companion), [companion]);
  const { name, author, frames } = companion;
  const verb = replaces ? tr("Reemplazar") : tr("Agregar");
  function save() {
    const onSuccess = () => {
      notify(tr("{name} ya te acompaña", { name }));
      onAdded(companion.id);
    };
    add.mutate(file, { onSuccess });
  }
  return (
    <div className="form">
      <Stroll friend={friend} />
      <div>
        <h3>{name}</h3>
        <p className="muted">
          {aboutOf(companion)} {tr("De un archivo tuyo, hecho por {author}.", { author })}
          {replaces && ` ${tr("Reemplaza la versión {replaces} que ya tienes.", { replaces })}`}
        </p>
      </div>
      <div>
        <h3>{tr("Trae {length} cuadros", { length: frames.length })}</h3>
        <ul className="companion-frames">
          {frames.map((f) => (
            <li key={f}>
              <Mini friend={friend} frame={f} />
              {nameOf(f)}
            </li>
          ))}
        </ul>
        {frames.length < FRAMES.length && <p className="muted">{tr("Lo que falta, como correr o saltar, lo hace Keel con estos.")}</p>}
      </div>
      <p>{tr("Solo la ves tú. Es un dibujo: no trae código.")}</p>
      <footer className="sheet-foot">
        {add.isError && (
          <p className="error" role="alert">
            {messageOf(add.error)}
          </p>
        )}
        <button type="button" className="button strong" disabled={add.isPending} onClick={save}>
          {add.isPending ? tr("Agregando…") : verb}
        </button>
        <button type="button" className="button quiet" onClick={onCancel}>
          {tr("Cancelar")}
        </button>
      </footer>
    </div>
  );
}
