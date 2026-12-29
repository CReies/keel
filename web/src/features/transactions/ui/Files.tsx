import { FileList, type Shown } from "../../../shared/ui/blocks/FileList.tsx";
import { useRef, useState } from "react";
import type { NewFile } from "../../../shared/lib/pending.ts";
import { newId } from "../../../shared/lib/id.ts";
import { shrink } from "../../../shared/lib/device/photos.ts";
import { tr } from "../../../shared/language/tr.ts";

const MAX_FILES = 10;
const MAX_MB = 10;

/** Images are made smaller, as those for the assistant. One that cannot be read here is kept as it is. */
async function prepare(f: File, i: number): Promise<NewFile> {
  // They are sorted by it: in the order they were chosen, whichever is read first.
  const id = newId(Date.now() + i);
  const small = f.type.startsWith("image/") ? await shrink(f).catch(() => null) : null;
  return { id, name: small ? `${f.name.replace(/\.\w+$/, "")}.jpg` : f.name, blob: small ?? f };
}

/** What goes with a transaction. Nothing changes until it is saved. */
export function Attachments({ files, reading, onReading, onAdd, onRemove }: {
  files: Shown[];
  /** Saving waits for it, or they would be left out. */
  reading: boolean;
  onReading: (yes: boolean) => void;
  onAdd: (f: NewFile[]) => void;
  onRemove: (id: string) => void;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [error, setError] = useState("");

  async function add(list: File[]) {
    if (!list.length) return;
    onReading(true);
    const ready = await Promise.all(list.map(prepare));
    const fit = ready.filter((f) => f.blob.size > 0 && f.blob.size <= MAX_MB * 1024 * 1024);
    const room = fit.slice(0, MAX_FILES - files.length);
    onReading(false);
    if (fit.length < ready.length) setError(tr("Cada archivo puede pesar hasta {MAX_MB} MB y no puede estar vacío.", { MAX_MB }));
    else if (room.length < fit.length) setError(tr("Un movimiento admite hasta {MAX_FILES} adjuntos.", { MAX_FILES }));
    else setError("");
    if (room.length) onAdd(room);
  }

  return (
    <fieldset className="attachments">
      <legend>{tr("Adjuntos")}</legend>
      <FileList
        files={files}
        action={(f) => (
          <button type="button" className="button quiet" aria-label={tr("Quitar {name}", { name: f.name })} onClick={() => onRemove(f.id)}>
            {tr("Quitar")}
          </button>
        )}
      />
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <input
        ref={input}
        type="file"
        multiple
        hidden
        aria-label={tr("Archivos")}
        onChange={(e) => {
          void add([...(e.target.files ?? [])]);
          e.target.value = "";
        }}
      />
      <button type="button" className="button" disabled={reading} onClick={() => input.current?.click()}>
        {reading ? tr("Leyendo…") : tr("Adjuntar foto o documento")}
      </button>
    </fieldset>
  );
}
