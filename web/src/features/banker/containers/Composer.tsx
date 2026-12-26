import { pluralize } from "../../../shared/lib/money.ts";
import { asDataUrl, shrink } from "../../../shared/photos.ts";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { Icon } from "../../../shared/ui/elements/Icon.tsx";
import { newId } from "../../../shared/lib/id.ts";
import { useWide } from "../../../shared/lib/media.ts";
import { clock, type Attached } from "../model/banker.ts";
import { useRecorder } from "../facades/recorder.ts";

const MAX_PHOTOS = 4;
type Photo = { key: string; blob: Blob; url: string };

const PHOTO = "M4 8h3l1.6-2.5h6.8L17 8h3a1 1 0 0 1 1 1v9.5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1Zm8 9a3.6 3.6 0 1 0 0-7.2 3.6 3.6 0 0 0 0 7.2Z";
const MIC = "M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3ZM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21";
const SEND = "M12 19V5M6 11l6-6 6 6";

/** What is said to the assistant: text or a recording, with or without photos. */
export function Composer(p: {
  busy: boolean;
  reads: boolean;
  listens: boolean;
  onSend: (id: string, text: string, files: Attached) => Promise<void>;
}) {
  const wide = useWide();
  const [text, setText] = useState("");
  const [photos, setPhotos] = useState<Photo[]>([]);
  const [error, setError] = useState("");
  const [sending, setSending] = useState(false);
  const area = useRef<HTMLTextAreaElement>(null);
  const files = useRef<HTMLInputElement>(null);
  // The same one until it arrives: trying again does not repeat it.
  const id = useRef(newId());

  async function send(voice?: Blob, seconds?: number) {
    setSending(true);
    setError("");
    try {
      await p.onSend(id.current, text.trim(), { photos: photos.map((f) => f.blob), ...(voice && { voice }), ...(seconds && { seconds }) });
      id.current = newId();
      setText("");
      setPhotos([]);
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setSending(false);
      if (wide) area.current?.focus();
    }
  }
  const { seconds, start, stop } = useRecorder((voice, n) => void send(voice, n), setError);
  const disabled = sending || p.busy;
  const empty = !text.trim() && !photos.length;

  // It grows with the text.
  useEffect(() => {
    const a = area.current;
    if (!a) return;
    a.style.height = "auto";
    a.style.height = `${a.scrollHeight + 2}px`;
  }, [text, seconds]);

  async function add(list: Iterable<File>) {
    const images = [...list].filter((f) => f.type.startsWith("image/"));
    if (!images.length) return;
    setError(photos.length + images.length > MAX_PHOTOS ? `Hasta ${MAX_PHOTOS} fotos por mensaje.` : "");
    try {
      const read = await Promise.all(
        images.slice(0, MAX_PHOTOS - photos.length).map(async (f) => {
          const blob = await shrink(f);
          return { key: newId(), blob, url: await asDataUrl(blob) };
        }),
      );
      setPhotos((prev) => [...prev, ...read].slice(0, MAX_PHOTOS));
    } catch {
      setError("Esa imagen no se pudo leer. Prueba con otra.");
    }
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!disabled && !empty) void send();
  }

  if (seconds !== null) {
    return (
      <div className="composer recording">
        <p role="timer" aria-label="Grabando">
          Grabando {clock(seconds)}
          {photos.length > 0 && `, con ${pluralize(photos.length, "foto")}`}
        </p>
        <button type="button" className="button quiet" onClick={() => stop(false)}>
          Descartar
        </button>
        <button type="button" className="button strong" onClick={() => stop(true)}>
          Enviar
        </button>
      </div>
    );
  }
  return (
    <form className="composer" onSubmit={onSubmit}>
      {photos.length > 0 && (
        <ul className="previews">
          {photos.map((f, i) => (
            <li key={f.key}>
              <img src={f.url} alt={`Foto ${i + 1}`} />
              <button type="button" className="button" aria-label={`Quitar la foto ${i + 1}`} onClick={() => setPhotos(photos.filter((x) => x !== f))}>
                Quitar
              </button>
            </li>
          ))}
        </ul>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <textarea
        ref={area}
        aria-label="Mensaje"
        rows={1}
        value={text}
        maxLength={4000}
        placeholder={sending ? "Enviando…" : "Almuerzo, 25.000 en efectivo"}
        onChange={(e) => setText(e.target.value)}
        onPaste={(e) => {
          if (p.reads && e.clipboardData.files.length) void add(e.clipboardData.files);
        }}
        onKeyDown={(e) => {
          if (wide && e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) onSubmit(e);
        }}
      />
      {p.reads && (
        <>
          <input
            ref={files}
            type="file"
            accept="image/*"
            multiple
            hidden
            aria-label="Fotos"
            onChange={(e) => {
              void add(e.target.files ?? []);
              e.target.value = "";
            }}
          />
          <button type="button" className="button icon" aria-label="Agregar una foto" disabled={disabled} onClick={() => files.current?.click()}>
            <Icon d={PHOTO} />
          </button>
        </>
      )}
      {p.listens && !text.trim() && (
        <button type="button" className={`button icon ${empty ? "strong" : ""}`} aria-label="Grabar una nota de voz" disabled={disabled} onClick={start}>
          <Icon d={MIC} />
        </button>
      )}
      {(!p.listens || !empty) && (
        <button className="button strong icon" aria-label="Enviar" disabled={disabled || empty}>
          <Icon d={SEND} />
        </button>
      )}
    </form>
  );
}
