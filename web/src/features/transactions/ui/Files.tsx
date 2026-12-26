import { useEffect, useRef, useState, type ReactNode } from "react";
import type { FileView } from "../../../api/types/FileView";
import type { NewFile } from "../../../shared/lib/pending.ts";
import { newId } from "../../../shared/lib/id.ts";
import { asDataUrl, shrink } from "../../../shared/photos.ts";

const MAX_FILES = 10;
const MAX_MB = 10;

/** One of Keel, or one that is only here, with its content. */
type Shown = FileView & { blob?: Blob };

const sizeOf = (bytes: number) => (bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1).replace(".", ",")} MB`);

/** The photos and documents of something, to open them. `action` is what can be done with each one. */
export function FileList({ files, action }: { files: Shown[]; action?: (f: Shown) => ReactNode }) {
  if (!files.length) return null;
  return (
    <ul className="files">
      {files.map((f) => (
        <li key={f.id}>
          {f.blob ? (
            <span className="file">
              <Preview file={f} />
              <Name file={f} />
            </span>
          ) : (
            <a className="file" href={`/api/files/${f.id}`} target="_blank" rel="noopener">
              <Preview file={f} />
              <Name file={f} />
            </a>
          )}
          {action?.(f)}
        </li>
      ))}
    </ul>
  );
}

const Name = ({ file: f }: { file: Shown }) => (
  <span className="file-name">
    {f.name} <span className="muted">{sizeOf(f.size)}</span>
  </span>
);

function Preview({ file: f }: { file: Shown }) {
  const isImage = ["image/jpeg", "image/png", "image/webp"].includes(f.mime);
  const [url, setUrl] = useState(f.blob ? "" : `/api/files/${f.id}`);
  useEffect(() => {
    if (f.blob && isImage) void asDataUrl(f.blob).then(setUrl, () => {});
  }, [f.blob, isImage]);
  if (isImage && url) return <img src={url} alt="" loading="lazy" onError={() => setUrl("")} />;
  return <span className="file-kind">{/\.(\w{1,4})$/.exec(f.name)?.[1]?.toUpperCase() ?? "Archivo"}</span>;
}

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
    if (fit.length < ready.length) setError(`Cada archivo puede pesar hasta ${MAX_MB} MB y no puede estar vacío.`);
    else if (room.length < fit.length) setError(`Un movimiento admite hasta ${MAX_FILES} adjuntos.`);
    else setError("");
    if (room.length) onAdd(room);
  }

  return (
    <fieldset className="attachments">
      <legend>Adjuntos</legend>
      <FileList
        files={files}
        action={(f) => (
          <button type="button" className="button quiet" aria-label={`Quitar ${f.name}`} onClick={() => onRemove(f.id)}>
            Quitar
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
        aria-label="Archivos"
        onChange={(e) => {
          void add([...(e.target.files ?? [])]);
          e.target.value = "";
        }}
      />
      <button type="button" className="button" disabled={reading} onClick={() => input.current?.click()}>
        {reading ? "Leyendo…" : "Adjuntar foto o documento"}
      </button>
    </fieldset>
  );
}
