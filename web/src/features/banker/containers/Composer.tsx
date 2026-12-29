import { pluralize } from "../../../shared/lib/money/money.ts";
import { asDataUrl, shrink } from "../../../shared/lib/device/photos.ts";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { Icon } from "../../../shared/ui/elements/Icon.tsx";
import { newId } from "../../../shared/lib/id.ts";
import { useWide } from "../../../shared/lib/device/media.ts";
import { clock, type Attached } from "../model/banker.ts";
import { useRecorder } from "../facades/recorder.ts";
import { tr } from "../../../shared/language/tr.ts";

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
  const [retry, setRetry] = useState<{ voice: Blob; seconds: number }>();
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
      setRetry(undefined);
      id.current = newId();
      setText("");
      setPhotos([]);
    } catch (e) {
      if (voice && seconds) setRetry({ voice, seconds });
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
    setError(photos.length + images.length > MAX_PHOTOS ? tr("Hasta {MAX_PHOTOS} fotos por mensaje.", { MAX_PHOTOS }) : "");
    try {
      const read = await Promise.all(
        images.slice(0, MAX_PHOTOS - photos.length).map(async (f) => {
          const blob = await shrink(f);
          return { key: newId(), blob, url: await asDataUrl(blob) };
        }),
      );
      setPhotos((prev) => [...prev, ...read].slice(0, MAX_PHOTOS));
    } catch {
      setError(tr("Esa imagen no se pudo leer. Prueba con otra."));
    }
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!disabled && !empty) void send();
  }

  function discardVoice() {
    setRetry(undefined);
    setError("");
  }

  if (retry) return <RetryVoice error={error} sending={sending} disabled={disabled} onDiscard={discardVoice} onRetry={() => void send(retry.voice, retry.seconds)} />;
  if (seconds !== null) return <Recording seconds={seconds} photos={photos.length} stop={stop} />;

  return (
    <form className="composer" onSubmit={onSubmit}>
      {photos.length > 0 && (
        <ul className="previews">
          {photos.map((f, i) => (
            <li key={f.key}>
              <img src={f.url} alt={tr("Foto {value}", { value: i + 1 })} />
              <button type="button" className="button" aria-label={tr("Quitar la foto {value}", { value: i + 1 })} onClick={() => setPhotos(photos.filter((x) => x !== f))}>
                {tr("Quitar")}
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
        aria-label={tr("Mensaje")}
        rows={1}
        value={text}
        maxLength={4000}
        placeholder={sending ? tr("Enviando…") : tr("Almuerzo, 25.000 en efectivo")}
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
            aria-label={tr("Fotos")}
            onChange={(e) => {
              void add(e.target.files ?? []);
              e.target.value = "";
            }}
          />
          <button type="button" className="button icon" aria-label={tr("Agregar una foto")} disabled={disabled} onClick={() => files.current?.click()}>
            <Icon d={PHOTO} />
          </button>
        </>
      )}
      {p.listens && !text.trim() && (
        <button type="button" className={`button icon ${empty ? "strong" : ""}`} aria-label={tr("Grabar una nota de voz")} disabled={disabled} onClick={start}>
          <Icon d={MIC} />
        </button>
      )}
      {(!p.listens || !empty) && (
        <button className="button strong icon" aria-label={tr("Enviar")} disabled={disabled || empty}>
          <Icon d={SEND} />
        </button>
      )}
    </form>
  );
}

function RetryVoice({ error, sending, disabled, onDiscard, onRetry }: {
  error: string; sending: boolean; disabled: boolean; onDiscard: () => void; onRetry: () => void;
}) {
  return (
    <div className="composer recording">
      {error && <p role="alert" className="error">{error}</p>}
      <button type="button" className="button quiet" disabled={sending} onClick={onDiscard}>{tr("Descartar")}</button>
      <button type="button" className="button strong" disabled={disabled} onClick={onRetry}>{tr("Reintentar")}</button>
    </div>
  );
}

function Recording({ seconds, photos, stop }: { seconds: number; photos: number; stop: (send: boolean) => void }) {
    return (
      <div className="composer recording">
        <p role="timer" aria-label={tr("Grabando")}>
          {photos > 0 ? tr("Grabando {time}, con {count}", { time: clock(seconds), count: pluralize(photos, "foto") }) : tr("Grabando {time}", { time: clock(seconds) })}
        </p>
        <button type="button" className="button quiet" onClick={() => stop(false)}>
          {tr("Descartar")}
        </button>
        <button type="button" className="button strong" onClick={() => stop(true)}>
          {tr("Enviar")}
        </button>
      </div>
    );
}
